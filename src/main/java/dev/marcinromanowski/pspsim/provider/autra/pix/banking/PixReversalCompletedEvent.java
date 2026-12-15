package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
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
      PixReversal reversal,
      PixReceipt original,
      PixBankingAccounts.Account account,
      @Nullable String idempotencyKey,
      IdGenerator ids) {
    if (reversal.landsAs() != PixReversalStatus.COMPLETED || reversal.answeredCompleted()) {
      return Optional.empty();
    }
    String eventId = AutraIdentifiers.timeOrderedUuidAt(reversal.landsAt(), ids);
    String landed = reversal.landsAt().toString();
    Map<String, AutraJson> fields = new LinkedHashMap<>();
    fields.put("eventId", AutraJson.text(eventId));
    fields.put("eventType", AutraJson.text(TYPE));
    fields.put("occurredAt", AutraJson.text(landed));
    fields.put("tenantId", AutraJson.text(account.tenantId()));
    fields.put("status", AutraJson.text(PixReversalStatus.COMPLETED.name()));
    String userDocument = account.userDocument();
    if (userDocument != null) {
      fields.put("userDocument", AutraJson.text(userDocument));
    }
    String ownerId = account.ownerId();
    if (ownerId != null) {
      fields.put("ownerId", AutraJson.text(ownerId));
    }
    fields.put("accountUuid", AutraJson.text(reversal.address().account()));
    fields.put("endToEnd", AutraJson.text(reversal.endToEnd()));
    fields.put("amount", AutraJson.number(reversal.amount().toPlainString()));
    fields.put("counterpartyName", AutraJson.text(original.payer().text("name").orElseThrow()));
    Map<String, AutraJson> operationData = new LinkedHashMap<>();
    operationData.put("txId", AutraJson.text(reversal.originalBusinessKey()));
    operationData.put("paidAt", AutraJson.text(landed));
    operationData.put("creditor", original.payer());
    if (account.incubates(AutraIncubatingFeature.REVERSAL_CORRELATION)) {
      operationData.put("reversalId", AutraJson.text(reversal.address().id()));
      if (idempotencyKey != null) {
        operationData.put("idempotencyKey", AutraJson.text(idempotencyKey));
      }
    }
    fields.put("operationData", AutraJson.object(operationData));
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
