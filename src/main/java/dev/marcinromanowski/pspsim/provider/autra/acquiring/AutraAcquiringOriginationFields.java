package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;

public final class AutraAcquiringOriginationFields {

  private AutraAcquiringOriginationFields() {}

  public static final String IT_IS_LISTED_ALREADY =
      " The payment exists the moment this screen answers: it is on the Payments screen now, under"
          + " the paymentID above, and the actions offered there act on it.";

  public static final AFieldATesterFillsIn CURRENCY =
      AFieldATesterFillsIn.typed(
          AutraFields.CURRENCY,
          "currency",
          true,
          "Autra types this as a plain string and never as an enumeration, writes BRL in every"
              + " example and instructs \"Use BRL\" in prose. This simulator refuses no code,"
              + " because the contract refuses none.",
          "BRL");
}
