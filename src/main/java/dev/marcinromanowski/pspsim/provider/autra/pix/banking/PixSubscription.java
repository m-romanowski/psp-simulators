package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record PixSubscription(
    String id,
    String tenantId,
    String url,
    List<String> eventTypes,
    boolean enabled,
    Instant createdAt,
    Instant updatedAt) {
  PixSubscription {
    eventTypes = List.copyOf(eventTypes);
  }

  boolean delivers(String eventType, PixBankingAccounts.Account account) {
    return enabled
        && (eventTypes.contains("*")
            || (eventTypes.contains(eventType) && account.admitsAFilterNaming(eventType)));
  }

  AutraJson json(String secret) {
    Map<String, AutraJson> body = new LinkedHashMap<>();
    body.put("id", AutraJson.text(id));
    body.put("tenantId", AutraJson.text(tenantId));
    body.put("domain", AutraJson.text("pix-payments"));
    body.put("url", AutraJson.text(url));
    body.put("secret", AutraJson.text(secret));
    body.put(
        "eventTypes",
        AutraJson.array(eventTypes.stream().<AutraJson>map(AutraJson::text).toList()));
    body.put("enabled", AutraJson.flag(enabled));
    body.put("auth", AutraJson.object(Map.of("type", AutraJson.text("NONE"))));
    body.put("createdAt", AutraJson.text(createdAt.toString()));
    body.put("updatedAt", AutraJson.text(updatedAt.toString()));
    body.put("_secretShownOnce", AutraJson.flag(true));
    return AutraJson.object(body);
  }
}
