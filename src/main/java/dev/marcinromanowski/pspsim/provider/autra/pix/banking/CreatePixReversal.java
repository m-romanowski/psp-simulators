package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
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
import org.jspecify.annotations.Nullable;

final class CreatePixReversal {
  static final String OPERATION = "POST " + AutraPixBanking.REVERSALS_PATH;
  private static final int ATTEMPTS = 5;
  private final PixReversals reversals;
  private final PixCharges charges;
  private final PixReceipts receipts;
  private final KeyedExchangeLog log;
  private final IdGenerator ids;
  private final PixReversalWebhooks webhooks;

  CreatePixReversal(
      PixReversals reversals,
      PixCharges charges,
      PixReceipts receipts,
      KeyedExchangeLog log,
      IdGenerator ids,
      PixReversalWebhooks webhooks) {
    this.reversals = reversals;
    this.charges = charges;
    this.receipts = receipts;
    this.log = log;
    this.ids = ids;
    this.webhooks = webhooks;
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
        return repeated(context, request, key, held.get(), fingerprint);
      }
    }
    Optional<PixCharge> original = originalOf(request, context);
    PixReceipt receipt = original.map(PixCharge::receipt).orElse(null);
    if (original.isEmpty() || receipt == null) {
      return refused(ReversalRefusal.ORIGINAL_NOT_FOUND);
    }
    PixCharge charge = original.get();
    Instant now = context.now().truncatedTo(ChronoUnit.MICROS);
    Optional<ReversalRefusal> refusal =
        ReversalAdmission.refusalOf(
            request.reason(),
            request.amount().value(),
            receipt.paidAt(),
            charge.amount(),
            charge.reversals(),
            receipts.balance(context.testRunId(), context.accountId(), request.accountUuid()),
            context.now());
    if (refusal.isPresent()) {
      return refused(refusal.get());
    }
    PixReversal created = created(request, key, charge, receipt, fingerprint, now, context);
    if (receipts.debit(
            context.testRunId(), context.accountId(), request.accountUuid(), created.amount())
        != 1) {
      throw new IllegalStateException("A Pix Banking reversal debits an account with no balance.");
    }
    PixReversalCompletedEvent.of(created, account.tenantId(), ids)
        .ifPresent(event -> webhooks.completed(created, event, now));
    AutraOperationResult result =
        AutraOperationResult.succeeded(
            created.address().encoded(), AutraBody.restored(200, created.originalResponse()));
    recorded(
        context,
        request,
        created.businessKey(),
        KeyedOutcome.RAN_THE_OPERATION,
        created,
        result,
        true);
    return result;
  }

  private AutraOperationResult repeated(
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
      recorded(context, request, key, KeyedOutcome.REFUSED_AS_A_CONFLICT, held, conflict, false);
      return conflict;
    }
    AutraOperationResult replay =
        AutraOperationResult.succeeded(
            held.address().encoded(), AutraBody.restored(200, held.originalResponse()));
    recorded(context, request, key, KeyedOutcome.REPLAYED, held, replay, false);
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
      @Nullable String key,
      PixCharge charge,
      PixReceipt receipt,
      String fingerprint,
      Instant now,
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
              key != null ? key : AutraIdentifiers.randomUuidOf(ids),
              request.amount().value(),
              request.reason(),
              request.description(),
              now,
              now,
              PixReversalStatus.COMPLETED,
              null,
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
        "No unused reversal id and business key could be generated in " + ATTEMPTS + " attempts.");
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
      PixReversal reversal,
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
            reversal.address().encoded(),
            changed,
            null,
            context.now()));
  }
}
