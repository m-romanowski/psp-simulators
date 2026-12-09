package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.math.BigDecimal;
import java.util.Optional;

record BrlAmount(BigDecimal value, String compared) {
  static final String REFUSAL =
      "amount must be a positive JSON number with at most 10 integer digits and 2 decimal places.";
  private static final int MOST_DECIMAL_PLACES = 2;
  private static final long MOST_INTEGER_DIGITS = 10;

  static Optional<BrlAmount> of(String lexical) {
    BigDecimal sent;
    try {
      sent = new BigDecimal(lexical);
    } catch (NumberFormatException notANumber) {
      return Optional.empty();
    }
    if (sent.signum() <= 0
        || sent.scale() > MOST_DECIMAL_PLACES
        || (long) sent.precision() - sent.scale() > MOST_INTEGER_DIGITS) {
      return Optional.empty();
    }
    BigDecimal value = sent.setScale(Math.max(sent.scale(), 0));
    return Optional.of(new BrlAmount(value, value.stripTrailingZeros().toPlainString()));
  }
}
