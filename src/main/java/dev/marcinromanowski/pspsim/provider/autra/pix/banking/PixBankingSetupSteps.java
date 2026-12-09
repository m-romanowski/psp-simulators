package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import java.util.stream.Stream;

final class PixBankingSetupSteps {
  static final String NO_SUCH_STEP =
      "Autra's Pix Banking setup has no step under that key. Its steps are "
          + PixBankingSetup.KEY
          + ", which creates an EVP key, and "
          + PixBankingSetup.WEBHOOK
          + ", which subscribes to the Pix webhook.";
  static final String NEVER_A_SECRET =
      "The "
          + PixBankingSetup.WEBHOOK
          + " step takes url, eventTypes, enabled and auth, and never a secret: it keeps the signing"
          + " secret already active. A different secret is set by PUT"
          + " /v1/banking/webhooks/pix-payments through Autra's Banking API, which answers it"
          + " once.";
  static final String NO_SECRET_IS_ACTIVE =
      "No signing secret is active for this account, and this step never generates one, because"
          + " a generated secret would be shown nowhere. Set webhookSecret on the account on the"
          + " Configuration screen, or subscribe with PUT /v1/banking/webhooks/pix-payments"
          + " through Autra's Banking API, which answers the secret it generates once.";
  static final String SECRET = "secret";
  private static final String TYPE = "type";
  private static final String EVENT_TYPES = "eventTypes";
  private static final String ENABLED = "enabled";
  private static final String AUTH = "auth";

  private PixBankingSetupSteps() {}

  static boolean isOneOfItsSteps(String step) {
    return PixBankingSetup.KEY.equals(step) || PixBankingSetup.WEBHOOK.equals(step);
  }

  static AutraJson.JsonObject theKeyRequest(SequencedMap<String, String> fields) {
    Map<String, AutraJson> members = new LinkedHashMap<>();
    if (!fields.containsKey(TYPE)) {
      members.put(TYPE, AutraJson.text("EVP"));
    }
    fields.forEach((name, value) -> members.put(name, AutraJson.text(value)));
    return AutraJson.object(members);
  }

  static AutraJson.JsonObject theSubscriptionRequest(SequencedMap<String, String> fields) {
    Map<String, AutraJson> members = new LinkedHashMap<>();
    fields.forEach(
        (name, value) -> {
          if (!(isOneOf(name, EVENT_TYPES, ENABLED) && value.isBlank())) {
            members.put(name, memberOf(name, value));
          }
        });
    return AutraJson.object(members);
  }

  private static AutraJson memberOf(String name, String value) {
    if (EVENT_TYPES.equals(name)) {
      return AutraJson.array(
          Stream.of(value.split(",", -1))
              .<AutraJson>map(type -> AutraJson.text(type.strip()))
              .toList());
    }
    if (AUTH.equals(name)) {
      return AutraJson.object(Map.of(TYPE, AutraJson.text(value)));
    }
    if (ENABLED.equals(name) && isOneOf(value, "true", "false")) {
      return AutraJson.flag(Boolean.parseBoolean(value));
    }
    return AutraJson.text(value);
  }

  private static boolean isOneOf(String value, String one, String other) {
    return one.equals(value) || other.equals(value);
  }
}
