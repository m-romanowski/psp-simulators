package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.math.BigDecimal;
import java.util.Optional;

record BrlAmount(BigDecimal value, String compared) {
  static final String REFUSAL =
      "amount must be a positive JSON number with at most 10 integer digits and an exact value in cents.";
  private static final int MOST_DECIMAL_PLACES = 2;
  private static final long MOST_INTEGER_DIGITS = 10;

  static Optional<BrlAmount> of(String lexical) {
    BigDecimal sent;
    try {
      sent = new BigDecimal(lexical);
    } catch (NumberFormatException notANumber) {
      return Optional.empty();
    }
    if (sent.signum() <= 0 || (long) sent.precision() - sent.scale() > MOST_INTEGER_DIGITS) {
      return Optional.empty();
    }
    BigDecimal compared = sent.stripTrailingZeros();
    if (compared.scale() > MOST_DECIMAL_PLACES) {
      return Optional.empty();
    }
    BigDecimal supported = sent.scale() > MOST_DECIMAL_PLACES ? compared : sent;
    BigDecimal value = supported.setScale(Math.max(supported.scale(), 0));
    return Optional.of(new BrlAmount(value, compared.toPlainString()));
  }
}
