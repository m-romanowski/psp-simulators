package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.credentials.Redaction;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record PixReceivedEvent(String eventId, Instant occurredAt, String body) {
  static final String TYPE = "pix_payment.received";

  static PixReceivedEvent of(PixCharge charge, PixReceipt receipt) {
    Map<String, AutraJson> fields = new LinkedHashMap<>();
    fields.put("eventId", AutraJson.text(receipt.eventId()));
    fields.put("eventType", AutraJson.text(TYPE));
    fields.put("occurredAt", AutraJson.text(receipt.paidAt().toString()));
    fields.put("tenantId", AutraJson.text(receipt.tenantId()));
    fields.put("status", AutraJson.text("RECEIVED"));
    fields.put("accountUuid", AutraJson.text(charge.address().account()));
    fields.put("endToEnd", AutraJson.text(receipt.endToEnd()));
    fields.put("amount", AutraJson.number(charge.amount().toString()));
    fields.put("counterpartyName", AutraJson.text(receipt.payer().text("name").orElseThrow()));
    Map<String, AutraJson> operationData = new LinkedHashMap<>();
    operationData.put("txId", AutraJson.text(charge.txId()));
    operationData.put("entryMode", AutraJson.text("QR_CODE_DYNAMIC"));
    operationData.put("paidAt", AutraJson.text(receipt.paidAt().toString()));
    operationData.put("payer", receipt.payer());
    fields.put("operationData", AutraJson.object(operationData));
    return new PixReceivedEvent(
        receipt.eventId(), receipt.paidAt(), AutraJsonWriter.toText(AutraJson.object(fields)));
  }

  WebhookPayload payload() {
    return new WebhookPayload(
        AutraFields.JSON,
        Map.of("User-Agent", List.of("Autra-Webhooks/1.0")),
        body.getBytes(StandardCharsets.UTF_8),
        Redaction.redact(
            AutraJsonReader.objectIn(body).orElseThrow().flatten(),
            AutraFields.SENSITIVE_DELIVERY_FIELDS));
  }
}
