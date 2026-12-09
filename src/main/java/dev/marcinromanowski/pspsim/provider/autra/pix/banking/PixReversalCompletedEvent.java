package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

record PixReversalCompletedEvent(String eventId, Instant occurredAt, String body) {
  static final String TYPE = "pix_reversal.completed";

  static Optional<PixReversalCompletedEvent> of(
      PixReversal reversal, String tenantId, IdGenerator ids) {
    if (reversal.landsAs() != PixReversalStatus.COMPLETED) {
      return Optional.empty();
    }
    String eventId = AutraIdentifiers.timeOrderedUuidAt(reversal.landsAt(), ids);
    Map<String, AutraJson> fields = new LinkedHashMap<>();
    fields.put("eventId", AutraJson.text(eventId));
    fields.put("eventType", AutraJson.text(TYPE));
    fields.put("occurredAt", AutraJson.text(reversal.landsAt().toString()));
    fields.put("tenantId", AutraJson.text(tenantId));
    fields.put("status", AutraJson.text(PixReversalStatus.COMPLETED.name()));
    fields.put("accountUuid", AutraJson.text(reversal.address().account()));
    fields.put("id", AutraJson.text(reversal.address().id()));
    fields.put("businessKey", AutraJson.text(reversal.businessKey()));
    fields.put("originalBusinessKey", AutraJson.text(reversal.originalBusinessKey()));
    fields.put("amount", AutraJson.number(reversal.amount().toPlainString()));
    fields.put("currency", AutraJson.text("BRL"));
    fields.put("reason", AutraJson.text(reversal.reason().name()));
    fields.put("dockReasonCode", AutraJson.text(reversal.reason().dockReasonCode()));
    if (reversal.description() != null) {
      fields.put("description", AutraJson.text(reversal.description()));
    }
    fields.put("createdAt", AutraJson.text(reversal.createdAt().toString()));
    fields.put("completedAt", AutraJson.text(reversal.landsAt().toString()));
    return Optional.of(
        new PixReversalCompletedEvent(
            eventId, reversal.landsAt(), AutraJsonWriter.toText(AutraJson.object(fields))));
  }

  boolean occurredBy(Instant now) {
    return !now.isBefore(occurredAt);
  }

  @Nullable Duration untilItOccursFrom(Instant now) {
    return occurredBy(now) ? null : Duration.between(now, occurredAt);
  }

  WebhookPayload payload() {
    return PixWebhookQueue.payloadOf(body);
  }
}
