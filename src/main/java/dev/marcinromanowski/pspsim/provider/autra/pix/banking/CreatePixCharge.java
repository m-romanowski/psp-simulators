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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;

final class CreatePixCharge {
  static final String OPERATION = "POST " + AutraPixBanking.IMMEDIATE_PATH;
  static final String KEY = "idempotencyKey";
  private final PixCharges charges;
  private final PixKeys keys;
  private final KeyedExchangeLog log;
  private final IdGenerator ids;
  private final String baseUrl;

  CreatePixCharge(
      PixCharges charges, PixKeys keys, KeyedExchangeLog log, IdGenerator ids, String baseUrl) {
    this.charges = charges;
    this.keys = keys;
    this.log = log;
    this.ids = ids;
    this.baseUrl = baseUrl;
  }

  AutraOperationResult handle(
      AutraApiCall call, PixBankingAccounts.Account account, AutraCallContext context) {
    ImmediateChargeRequest request;
    try {
      request =
          ImmediateChargeRequest.parsed(
              call.body()
                  .orElseThrow(
                      () -> new ChargeInputRejected("BAD_REQUEST", "A JSON object is required.")),
              context.now());
    } catch (ChargeInputRejected invalidRequest) {
      return BankingAnswers.chargeRefused(
          400,
          invalidRequest.code(),
          invalidRequest.detail(),
          RefusalSubject.noObjectWasNamed("The Pix charge request is invalid."));
    }
    if (!account.accountUuid().equals(request.accountUuid())) {
      return BankingAnswers.noAccount();
    }
    if (keys.of(context.testRunId(), context.accountId()).stream()
        .noneMatch(
            key ->
                key.value().equals(request.pixKey())
                    && key.accountUuid().equals(request.accountUuid()))) {
      return BankingAnswers.chargeRefused(
          400,
          "INVALID_PIX_KEY",
          "The Pix key is not active on this account.",
          RefusalSubject.noObjectWasNamed("The charge names no active Pix key of this account."));
    }
    String fingerprint = log.fingerprintOf(context.testRunId(), request.fingerprinted());
    Optional<PixCharge> held =
        charges.underKey(
            context.testRunId(),
            context.accountId(),
            request.accountUuid(),
            request.idempotencyKey());
    if (held.isPresent()) {
      PixCharge charge = held.get();
      if (!charge.fingerprint().equals(fingerprint)) {
        AutraOperationResult conflict =
            BankingAnswers.chargeRefused(
                409,
                "IDEMPOTENCY_CONFLICT",
                "This key was used with a different charge request.",
                RefusalSubject.theObject(charge.address().encoded()));
        recorded(
            context,
            request,
            KeyedOutcome.REFUSED_AS_A_CONFLICT,
            charge.address().encoded(),
            conflict,
            false);
        return conflict;
      }
      AutraOperationResult replay =
          AutraOperationResult.succeeded(
              charge.address().encoded(), AutraBody.restored(200, charge.originalResponse()));
      recorded(context, request, KeyedOutcome.REPLAYED, charge.address().encoded(), replay, false);
      return replay;
    }
    Instant created = context.now().truncatedTo(ChronoUnit.MICROS);
    for (int attempt = 0; attempt < 5; attempt++) {
      PixChargeAddress address =
          new PixChargeAddress(
              context.accountId(), request.accountUuid(), AutraIdentifiers.uuidOf(ids));
      String qr =
          baseUrl
              + AutraPixBanking.PAYER_PATH
              + "?testRunId="
              + URLEncoder.encode(context.testRunId().value(), StandardCharsets.UTF_8)
              + "&charge="
              + URLEncoder.encode(address.encoded(), StandardCharsets.UTF_8);
      PixCharge charge =
          new PixCharge(
              context.testRunId(),
              address,
              request.idempotencyKey(),
              request.pixKey(),
              request.amount(),
              request.expirationSeconds(),
              created,
              created.plusSeconds(request.expirationSeconds()),
              qr,
              fingerprint,
              "",
              context.origin());
      AutraBody response = AutraBody.of(200, charge.jsonAt(created));
      PixCharge stored = charge.withOriginalResponse(response.text());
      if (charges.insert(stored)) {
        AutraOperationResult first = AutraOperationResult.succeeded(address.encoded(), response);
        recorded(context, request, KeyedOutcome.RAN_THE_OPERATION, address.encoded(), first, true);
        return first;
      }
    }
    throw new IllegalStateException("No unused charge UUID could be generated in 5 attempts.");
  }

  private void recorded(
      AutraCallContext context,
      ImmediateChargeRequest request,
      KeyedOutcome outcome,
      String object,
      AutraOperationResult result,
      boolean changed) {
    log.record(
        new KeyedObservation(
            context.testRunId(),
            context.accountId(),
            KEY,
            request.idempotencyKey(),
            new KeyedScope(Map.of("operation", OPERATION, "accountUuid", request.accountUuid())),
            OPERATION,
            outcome,
            request.fingerprinted(),
            result.body().asAKeyedAnswer(),
            object,
            changed,
            null,
            context.now()));
  }
}
