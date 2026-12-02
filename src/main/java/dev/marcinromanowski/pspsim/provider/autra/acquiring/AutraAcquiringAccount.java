package dev.marcinromanowski.pspsim.provider.autra.acquiring;

public record AutraAcquiringAccount(
    String accountId,
    String documentId,
    AutraMerchantNotFound merchantNotFoundStatus,
    String authorizerRejectedMessage) {}
