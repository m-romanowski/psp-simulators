package dev.marcinromanowski.pspsim.provider.autra.acquiring;

public final class AutraAcquiringDeclarations {

  private AutraAcquiringDeclarations() {}

  public static final String NO_CUSTOMER =
      "provider autra publishes no customer, payer or owner object anywhere on its acquiring"
          + " surface: the only party field these endpoints carry is documentId, which this"
          + " contract carries as the merchant's own CPF or CNPJ, so nothing here names a payer a"
          + " later call could address";

  public static final String NO_PROCESSING_OUTCOME =
      "provider autra publishes two statuses that mean accepted-but-unsettled, REFUND_PENDING and"
          + " PARTIAL_REFUND_PENDING, and publishes them on the void endpoint alone as \"aceito"
          + " para analise; o resultado definitivo chega depois pelo webhook"
          + " acquiring.financial_cycle, correlacionado por rrn\". It publishes that event's"
          + " payload nowhere, and it never says which status a resolved reversal lands on, so"
          + " there is no published outcome for a rule to settle a held one with. The"
          + " pre-authorization, the capture and the initialize of this contract publish no"
          + " in-flight status at all";
}
