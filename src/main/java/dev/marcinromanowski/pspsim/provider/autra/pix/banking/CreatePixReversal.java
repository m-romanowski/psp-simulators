package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.fault.AppliedFault;
import dev.marcinromanowski.pspsim.kernel.fault.FaultPlacement;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedOutcome;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedScope;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedObservation;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import org.jspecify.annotations.Nullable;

final class CreatePixReversal {
  static final String OPERATION = "POST " + AutraPixBanking.REVERSALS_PATH;
  private static final int ATTEMPTS = 5;
  private final PixReversals reversals;
  private final PixCharges charges;
  private final PixReceipts receipts;
  private final PixBankingBalances balances;
  private final KeyedExchangeLog log;
  private final IdGenerator ids;
  private final PixReversalWebhooks webhooks;
  private final PixBankingScenarios scenarios;

  CreatePixReversal(
      PixReversals reversals,
      PixCharges charges,
      PixReceipts receipts,
      PixBankingBalances balances,
      KeyedExchangeLog log,
      IdGenerator ids,
      PixReversalWebhooks webhooks,
      PixBankingScenarios scenarios) {
    this.reversals = reversals;
    this.charges = charges;
    this.receipts = receipts;
    this.balances = balances;
    this.log = log;
    this.ids = ids;
    this.webhooks = webhooks;
    this.scenarios = scenarios;
  }

  AutraOperationResult handle(
      AutraApiCall call, PixBankingAccounts.Account account, AutraCallContext context) {
    PixReversalRequest request;
    try {
      request = PixReversalRequest.parsed(call);
    } catch (BankingInputRejected invalidRequest) {
      return BankingAnswers.refused(
          400,
          invalidRequest.code(),
          invalidRequest.detail(),
          RefusalSubject.noObjectWasNamed("The Pix reversal request is invalid."));
    }
    if (!account.accountUuid().equals(request.accountUuid())) {
      return BankingAnswers.noAccount();
    }
    String key = request.idempotencyKey();
    if (key != null) {
      Optional<PixReversal> held =
          reversals.underKey(context.testRunId(), context.accountId(), request.accountUuid(), key);
      if (held.isPresent()) {
        return repeated(call, context, request, held.get());
      }
    }
    reversals.releaseLandedFailures(
        context.testRunId(),
        context.accountId(),
        request.accountUuid(),
        context.now().truncatedTo(ChronoUnit.MICROS));
    Optional<PixCharge> original = originalOf(request, context);
    PixReceipt receipt = original.map(PixCharge::receipt).orElse(null);
    if (original.isEmpty() || receipt == null) {
      return refused(ReversalRefusal.ORIGINAL_NOT_FOUND);
    }
    PixCharge charge = original.get();
    Optional<ReversalRefusal> closed = request.reason().refusalAt(receipt.paidAt(), context.now());
    if (closed.isPresent()) {
      return refused(closed.get());
    }
    if (!PixEndToEnd.fits(context.now().truncatedTo(ChronoUnit.MICROS))) {
      return refused(ReversalRefusal.END_TO_END_YEAR_OUT_OF_RANGE);
    }
    Optional<ReversalRejection> rejection =
        ReversalAdmission.rejectionOf(
            request.amount().value(),
            charge.amount(),
            charge.reversals(),
            balances.at(
                context.testRunId(), context.accountId(), request.accountUuid(), context.now()),
            context.now());
    String businessKey = key != null ? key : unusedBusinessKey(context, request.accountUuid());
    if (rejection.isPresent()) {
      AutraOperationResult rejected =
          rejected(request, businessKey, charge, receipt, rejection.get(), context);
      recorded(context, request, businessKey, KeyedOutcome.RAN_THE_OPERATION, rejected, true);
      return rejected;
    }
    AutraOperationResult result =
        scenarios.reverse(
            call,
            context,
            request.accountUuid(),
            businessKey,
            request.amount().value(),
            () ->
                rejected(
                    request,
                    businessKey,
                    charge,
                    receipt,
                    ReversalRejection.SCENARIO_REFUSAL,
                    context),
            landing -> accepted(request, businessKey, charge, receipt, landing, account, context));
    if (result.outcome() != ProviderOutcome.UNKNOWN) {
      recorded(context, request, businessKey, KeyedOutcome.RAN_THE_OPERATION, result, true);
    }
    return result;
  }

  private String unusedBusinessKey(AutraCallContext context, String account) {
    for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
      String drawn = AutraIdentifiers.randomUuidOf(ids);
      if (reversals.underKey(context.testRunId(), context.accountId(), account, drawn).isEmpty()) {
        return drawn;
      }
    }
    throw new IllegalStateException(
        "No unused reversal businessKey could be generated in " + ATTEMPTS + " attempts.");
  }

  private AutraOperationResult accepted(
      PixReversalRequest request,
      String businessKey,
      PixCharge charge,
      PixReceipt receipt,
      PixReversalLanding landing,
      PixBankingAccounts.Account account,
      AutraCallContext context) {
    Instant now = context.now().truncatedTo(ChronoUnit.MICROS);
    PixReversal created =
        inserted(
            now,
            (id, endToEnd) ->
                drafted(
                    id,
                    endToEnd,
                    request,
                    businessKey,
                    charge,
                    receipt,
                    now,
                    landing.landsAt(now),
                    landing.landsAs(),
                    landing.readsBeforeLanding(),
                    landing.lastError(),
                    landing.answeredCompleted(),
                    false,
                    context));
    if (created.debitsTheStoredBalance()
        && receipts.debit(
                context.testRunId(), context.accountId(), request.accountUuid(), created.amount())
            != 1) {
      throw new IllegalStateException("A Pix Banking reversal debits an account with no balance.");
    }
    PixReversalCompletedEvent.of(created, receipt, account, request.idempotencyKey(), ids)
        .ifPresent(event -> webhooks.completed(created, account, event, now));
    return AutraOperationResult.succeeded(
        created.address().encoded(), AutraBody.of(200, created.answeredJson()));
  }

  private AutraOperationResult repeated(
      AutraApiCall call, AutraCallContext context, PixReversalRequest request, PixReversal held) {
    AutraOperationResult current =
        AutraOperationResult.succeeded(
            held.address().encoded(), AutraBody.of(200, held.jsonAt(context.now())));
    AutraOperationResult replay =
        scenarios.reverse(
            call,
            context,
            held.address().account(),
            held.businessKey(),
            held.amount(),
            () -> current,
            landing -> current);
    if (replay.outcome() != ProviderOutcome.UNKNOWN) {
      recorded(
          context,
          request,
          held.businessKey(),
          KeyedOutcome.ANSWERED_THE_OBJECT_AS_IT_STANDS,
          replay,
          false);
    }
    return replay;
  }

  private Optional<PixCharge> originalOf(PixReversalRequest request, AutraCallContext context) {
    Optional<String> businessKey = request.reference(PixReversalRequest.BUSINESS_KEY);
    if (businessKey.isPresent()) {
      return charges.underKey(
          context.testRunId(), context.accountId(), request.accountUuid(), businessKey.get());
    }
    if (request.reference(PixReversalRequest.RECEIVED_ID).isPresent()) {
      return Optional.empty();
    }
    return request
        .reference(PixReversalRequest.END_TO_END)
        .flatMap(
            endToEnd ->
                charges.paidWith(
                    context.testRunId(), context.accountId(), request.accountUuid(), endToEnd));
  }

  private AutraOperationResult rejected(
      PixReversalRequest request,
      String businessKey,
      PixCharge charge,
      PixReceipt receipt,
      ReversalRejection rejection,
      AutraCallContext context) {
    Instant now = context.now().truncatedTo(ChronoUnit.MICROS);
    AutraBody answer =
        BankingAnswers.error(ReversalRejection.STATUS, ReversalRejection.CODE, rejection.reason());
    PixReversal created =
        inserted(
            now,
            (id, endToEnd) ->
                drafted(
                    id,
                    endToEnd,
                    request,
                    businessKey,
                    charge,
                    receipt,
                    now,
                    now,
                    PixReversalStatus.FAILED,
                    PixReversalStatus.ACCEPTED,
                    rejection.reason(),
                    false,
                    true,
                    context));
    return AutraOperationResult.failed(
        RefusalSubject.theObject(created.address().encoded()), answer);
  }

  private PixReversal inserted(Instant now, BiFunction<String, String, PixReversal> withIds) {
    for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
      String id = AutraIdentifiers.uuidOf(ids);
      PixReversal reversal = withIds.apply(id, PixEndToEnd.at(now, ids));
      if (reversals.insert(reversal)) {
        return reversal;
      }
    }
    throw new IllegalStateException(
        "No unused reversal id and endToEnd could be generated in " + ATTEMPTS + " attempts.");
  }

  private static PixReversal drafted(
      String id,
      String endToEnd,
      PixReversalRequest request,
      String businessKey,
      PixCharge charge,
      PixReceipt receipt,
      Instant now,
      Instant landsAt,
      PixReversalStatus landsAs,
      PixReversalStatus readsBeforeLanding,
      @Nullable String lastError,
      boolean answeredCompleted,
      boolean released,
      AutraCallContext context) {
    return new PixReversal(
        context.testRunId(),
        new PixReversalAddress(context.accountId(), request.accountUuid(), id),
        charge.address(),
        charge.txId(),
        receipt.endToEnd(),
        businessKey,
        endToEnd,
        request.amount().value(),
        request.reason(),
        request.description(),
        now,
        landsAt,
        landsAs,
        readsBeforeLanding,
        lastError,
        answeredCompleted,
        released,
        context.origin());
  }

  private static AutraOperationResult refused(ReversalRefusal refusal) {
    return BankingAnswers.refused(
        refusal.status(),
        refusal.name(),
        refusal.message(),
        RefusalSubject.noObjectWasNamed(refusal.subject()));
  }

  private void recorded(
      AutraCallContext context,
      PixReversalRequest request,
      String key,
      KeyedOutcome outcome,
      AutraOperationResult result,
      boolean changed) {
    log.record(
        new KeyedObservation(
            context.testRunId(),
            context.accountId(),
            PixReversalRequest.KEY_FIELD,
            key,
            new KeyedScope(
                Map.of(KeyedScope.OPERATION, OPERATION, "accountUuid", request.accountUuid())),
            OPERATION,
            outcome,
            request.fingerprinted(),
            result.body().asAKeyedAnswer(),
            String.valueOf(result.providerObjectId()),
            changed,
            result.fault() == null
                ? null
                : new AppliedFault(result.fault().kind(), FaultPlacement.AFTER_THE_OPERATION),
            context.now()));
  }
}
