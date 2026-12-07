package dev.marcinromanowski.pspsim.provider.autra.acquiring;

public final class AutraAcquiringDeclarations {

  private AutraAcquiringDeclarations() {}

  public static final String NO_CUSTOMER =
      "provider autra publishes no customer, payer or owner object anywhere on its acquiring"
          + " surface: the only party field these endpoints carry is documentId, which this"
          + " contract carries as the merchant's own CPF or CNPJ, so nothing here names a payer a"
          + " later call could address";
}
