package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.money.Amount;
import java.math.BigDecimal;
import java.util.Optional;

public final class AutraAmounts {

  private AutraAmounts() {}

  public static Optional<String> lexicalIn(AutraJson.JsonObject body, String name) {
    Optional<String> number = body.number(name);
    return number.isPresent() ? number : body.text(name);
  }

  public static Optional<BigDecimal> numberOf(String lexical) {
    return Amount.of(lexical).number();
  }

  public static boolean isTypedAsANumber(String lexical) {
    return AutraJsonReader.isANumber(lexical);
  }

  public static boolean isAboveZero(String lexical) {
    return isTypedAsANumber(lexical)
        && numberOf(lexical).filter(value -> value.signum() > 0).isPresent();
  }

  public static int compare(String left, BigDecimal right) {
    return numberOf(left).orElse(BigDecimal.ZERO).compareTo(right);
  }
}
