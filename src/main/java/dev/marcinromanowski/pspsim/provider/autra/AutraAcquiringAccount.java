package dev.marcinromanowski.pspsim.provider.autra;

record AutraAcquiringAccount(
    String accountId,
    String documentId,
    AutraMerchantNotFound merchantNotFoundStatus,
    String authorizerRejectedMessage) {}
