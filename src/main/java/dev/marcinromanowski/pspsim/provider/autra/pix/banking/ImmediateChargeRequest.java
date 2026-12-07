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
      Set.of("accountUuid", "pixKey", "amount", "expirationSeconds", "idempotencyKey");

  private static final int MOST_DECIMAL_PLACES = 2;

  private static final long MOST_INTEGER_DIGITS = 10;

  static ImmediateChargeRequest parsed(AutraJson.JsonObject body, Instant now) {
    if (!FIELDS.containsAll(body.members().keySet())) {
      throw new ChargeInputRejected(
          "BAD_REQUEST",
          "This simulator accepts only accountUuid, pixKey, amount, expirationSeconds and idempotencyKey.");
    }
    String account =
        body.text("accountUuid")
            .filter(v -> !v.isBlank())
            .orElseThrow(() -> new ChargeInputRejected("BAD_REQUEST", "accountUuid is required."));
    String key =
        body.text("pixKey")
            .filter(v -> !v.isBlank())
            .orElseThrow(
                () -> new ChargeInputRejected("INVALID_PIX_KEY", "An active Pix key is required."));
    BigDecimal amount;
    String comparedAmount;
    try {
      BigDecimal sent = new BigDecimal(body.number("amount").orElse(""));
      if (sent.signum() <= 0
          || sent.scale() > MOST_DECIMAL_PLACES
          || (long) sent.precision() - sent.scale() > MOST_INTEGER_DIGITS) {
        throw new NumberFormatException("Amount is outside the BRL shape.");
      }
      amount = sent.setScale(Math.max(sent.scale(), 0));
      comparedAmount = amount.stripTrailingZeros().toPlainString();
    } catch (NumberFormatException invalidAmount) {
      throw new ChargeInputRejected(
          "INVALID_AMOUNT",
          "amount must be a positive JSON number with at most 10 integer digits and 2 decimal"
              + " places.");
    }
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
      throw new ChargeInputRejected(
          "INVALID_EXPIRATION",
          "expirationSeconds must be a positive integer within the supported time range.");
    } catch (NumberFormatException invalidExpiration) {
      throw new ChargeInputRejected(
          "INVALID_EXPIRATION", "expirationSeconds must be a positive integer.");
    }
    String idempotency = body.text("idempotencyKey").orElse("");
    if (!idempotency.matches("[A-Za-z0-9]{26,35}")) {
      throw new ChargeInputRejected(
          "INVALID_IDEMPOTENCY_KEY",
          "idempotencyKey must contain 26 to 35 ASCII letters and digits.");
    }
    return new ImmediateChargeRequest(
        account, key, amount, comparedAmount, expiration, idempotency);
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
