package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;

final class AutraAcquiringOriginationFields {

  private AutraAcquiringOriginationFields() {}

  static final String IT_IS_LISTED_ALREADY =
      " The payment exists the moment this screen answers: it is on the Payments screen now, under"
          + " the paymentID above, and the actions offered there act on it.";

  static final AFieldATesterFillsIn CURRENCY =
      AFieldATesterFillsIn.typed(
          AutraFields.CURRENCY,
          "currency",
          true,
          "Autra types this as a plain string and never as an enumeration, writes BRL in every"
              + " example and instructs \"Use BRL\" in prose. This simulator refuses no code,"
              + " because the contract refuses none.",
          "BRL");
}
