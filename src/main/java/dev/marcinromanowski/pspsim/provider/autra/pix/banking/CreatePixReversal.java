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
    String fingerprint = log.fingerprintOf(context.testRunId(), request.fingerprinted());
    String key = request.idempotencyKey();
    if (key != null) {
      Optional<PixReversal> held =
          reversals.underKey(context.testRunId(), context.accountId(), request.accountUuid(), key);
      if (held.isPresent()) {
        return repeated(call, context, request, key, held.get(), fingerprint);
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
    Optional<ReversalRefusal> refusal =
        ReversalAdmission.refusalOf(
            request.reason(),
            request.amount().value(),
            receipt.paidAt(),
            charge.amount(),
            charge.reversals(),
            balances.at(
                context.testRunId(), context.accountId(), request.accountUuid(), context.now()),
            context.now());
    if (refusal.isPresent()) {
      return refused(refusal.get());
    }
    String businessKey = key != null ? key : unusedBusinessKey(context, request.accountUuid());
    AutraOperationResult result =
        scenarios.reverse(
            call,
            context,
            request.accountUuid(),
            businessKey,
            request.amount().value(),
            landing ->
                accepted(
                    request, businessKey, charge, receipt, fingerprint, landing, account, context));
    if (result.outcome() == ProviderOutcome.SUCCESS) {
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
      String fingerprint,
      PixReversalLanding landing,
      PixBankingAccounts.Account account,
      AutraCallContext context) {
    Instant now = context.now().truncatedTo(ChronoUnit.MICROS);
    PixReversal created =
        created(request, businessKey, charge, receipt, fingerprint, now, landing, context);
    if (created.debitsTheStoredBalance()
        && receipts.debit(
                context.testRunId(), context.accountId(), request.accountUuid(), created.amount())
            != 1) {
      throw new IllegalStateException("A Pix Banking reversal debits an account with no balance.");
    }
    PixReversalCompletedEvent.of(created, account.tenantId(), ids)
        .ifPresent(event -> webhooks.completed(created, event, now));
    return AutraOperationResult.succeeded(
        created.address().encoded(), AutraBody.restored(200, created.originalResponse()));
  }

  private AutraOperationResult repeated(
      AutraApiCall call,
      AutraCallContext context,
      PixReversalRequest request,
      String key,
      PixReversal held,
      String fingerprint) {
    if (!held.fingerprint().equals(fingerprint)) {
      AutraOperationResult conflict =
          BankingAnswers.refused(
              409,
              "IDEMPOTENCY_CONFLICT",
              "This key was used with a different reversal request.",
              RefusalSubject.theObject(held.address().encoded()));
      recorded(context, request, key, KeyedOutcome.REFUSED_AS_A_CONFLICT, conflict, false);
      return conflict;
    }
    AutraOperationResult replay =
        scenarios.reverse(
            call,
            context,
            request.accountUuid(),
            key,
            request.amount().value(),
            landing ->
                AutraOperationResult.succeeded(
                    held.address().encoded(), AutraBody.restored(200, held.originalResponse())));
    if (replay.outcome() == ProviderOutcome.SUCCESS) {
      recorded(context, request, key, KeyedOutcome.REPLAYED, replay, false);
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

  private PixReversal created(
      PixReversalRequest request,
      String businessKey,
      PixCharge charge,
      PixReceipt receipt,
      String fingerprint,
      Instant now,
      PixReversalLanding landing,
      AutraCallContext context) {
    for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
      PixReversal reversal =
          new PixReversal(
              context.testRunId(),
              new PixReversalAddress(
                  context.accountId(), request.accountUuid(), AutraIdentifiers.uuidOf(ids)),
              charge.address(),
              charge.txId(),
              receipt.endToEnd(),
              businessKey,
              request.amount().value(),
              request.reason(),
              request.description(),
              now,
              landing.landsAt(now),
              landing.landsAs(),
              landing.lastError(),
              false,
              fingerprint,
              "",
              context.origin());
      PixReversal stored =
          reversal.withOriginalResponse(AutraBody.of(200, reversal.acceptedJson()).text());
      if (reversals.insert(stored)) {
        return stored;
      }
    }
    throw new IllegalStateException(
        "No unused reversal id could be generated in " + ATTEMPTS + " attempts.");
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
            CreatePixCharge.KEY,
            key,
            new KeyedScope(Map.of("operation", OPERATION, "accountUuid", request.accountUuid())),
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
