package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.idempotency.FingerprintedRequest;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

record ImmediateChargeRequest(
    String accountUuid,
    String pixKey,
    BigDecimal amount,
    String comparedAmount,
    long expirationSeconds,
    String idempotencyKey) {
  static final long DEFAULT_EXPIRATION = 86400;
  private static final Instant END_OF_STORABLE_TIME = Instant.parse("+294277-01-01T00:00:00Z");
  private static final Set<String> FIELDS =
      Set.of(
          "accountUuid", "pixKey", "amount", "allowChange", "expirationSeconds", "idempotencyKey");

  static ImmediateChargeRequest parsed(AutraJson.JsonObject body, Instant now) {
    if (!FIELDS.containsAll(body.members().keySet())) {
      throw new BankingInputRejected(
          "BAD_REQUEST",
          "This simulator accepts only accountUuid, pixKey, amount, allowChange, expirationSeconds and idempotencyKey.");
    }
    requireFixedAmount(body);
    String account =
        body.text("accountUuid")
            .filter(v -> !v.isBlank())
            .orElseThrow(() -> new BankingInputRejected("BAD_REQUEST", "accountUuid is required."));
    String key =
        body.text("pixKey")
            .filter(v -> !v.isBlank())
            .orElseThrow(
                () ->
                    new BankingInputRejected("INVALID_PIX_KEY", "An active Pix key is required."));
    BrlAmount amount =
        BrlAmount.of(body.number("amount").orElse(""))
            .orElseThrow(() -> new BankingInputRejected("INVALID_AMOUNT", BrlAmount.REFUSAL));
    long expiration;
    try {
      expiration =
          body.has("expirationSeconds")
              ? new BigDecimal(body.number("expirationSeconds").orElse("")).longValueExact()
              : DEFAULT_EXPIRATION;
      if (expiration <= 0) {
        throw new ArithmeticException("Expiration must be positive.");
      }
      if (!now.plusSeconds(expiration).isBefore(END_OF_STORABLE_TIME)) {
        throw new DateTimeException("The charge expiry exceeds the stored timestamp range.");
      }
    } catch (ArithmeticException | DateTimeException invalidExpiration) {
      throw new BankingInputRejected(
          "INVALID_EXPIRATION",
          "expirationSeconds must be a positive integer within the supported time range.");
    } catch (NumberFormatException invalidExpiration) {
      throw new BankingInputRejected(
          "INVALID_EXPIRATION", "expirationSeconds must be a positive integer.");
    }
    String idempotency = body.text("idempotencyKey").orElse("");
    if (!idempotency.matches("[A-Za-z0-9]{26,35}")) {
      throw new BankingInputRejected(
          "INVALID_IDEMPOTENCY_KEY",
          "idempotencyKey must contain 26 to 35 ASCII letters and digits.");
    }
    return new ImmediateChargeRequest(
        account, key, amount.value(), amount.compared(), expiration, idempotency);
  }

  private static void requireFixedAmount(AutraJson.JsonObject body) {
    if (!body.has("allowChange")) {
      return;
    }
    if (!(body.member("allowChange") instanceof AutraJson.JsonFlag allowChange)) {
      throw new BankingInputRejected("BAD_REQUEST", "allowChange must be a boolean.");
    }
    if (allowChange.value()) {
      throw new BankingInputRejected(
          "BAD_REQUEST", "allowChange=true is not supported by this simulator.");
    }
  }

  FingerprintedRequest fingerprinted() {
    return new FingerprintedRequest(
        "POST",
        AutraPixBanking.IMMEDIATE_PATH,
        Map.of(
            "accountUuid",
            List.of(accountUuid),
            "pixKey",
            List.of(pixKey),
            "amount",
            List.of(comparedAmount),
            "expirationSeconds",
            List.of(Long.toString(expirationSeconds)),
            "idempotencyKey",
            List.of(idempotencyKey)));
  }
}
