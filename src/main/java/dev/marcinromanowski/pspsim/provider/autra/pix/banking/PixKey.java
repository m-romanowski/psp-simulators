package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.time.Instant;
import java.util.Map;

record PixKey(String value, String accountUuid, Instant createdAt) {
  AutraJson json() {
    return AutraJson.object(
        Map.of(
            "type", AutraJson.text("EVP"),
            "value", AutraJson.text(value),
            "status", AutraJson.text("ACTIVE"),
            "accountId", AutraJson.text(accountUuid),
            "createdAt", AutraJson.text(createdAt.toString())));
  }
}
