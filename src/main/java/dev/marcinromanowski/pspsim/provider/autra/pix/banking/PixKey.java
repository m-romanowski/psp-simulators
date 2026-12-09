package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

record PixKey(String value, String accountUuid, Instant createdAt) {
  AutraJson json() {
    Map<String, AutraJson> key = new LinkedHashMap<>();
    key.put("type", AutraJson.text("EVP"));
    key.put("value", AutraJson.text(value));
    key.put("status", AutraJson.text("ACTIVE"));
    key.put("accountId", AutraJson.text(accountUuid));
    key.put("createdAt", AutraJson.text(createdAt.toString()));
    return AutraJson.object(key);
  }
}
