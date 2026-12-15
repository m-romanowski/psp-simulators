package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PixReversalCompletedEventTest {
  private static final PixReceipt ORIGINAL =
      new PixReceipt("E2E", NOW, "event", "tenant", payer(), ObjectOrigin.PROVIDER_API);
  private static final PixBankingAccounts.Account OWNED =
      new PixBankingAccounts.Account(
          "bank",
          "tenant",
          "12345678000190",
          "owner-1",
          Set.of(AutraIncubatingFeature.REVERSAL_EVENT_FILTER));
  private static final PixBankingAccounts.Account LIVE =
      new PixBankingAccounts.Account("bank", "tenant", "98765432000110", "owner-2", Set.of());
  private final IdGenerator ids = mock(IdGenerator.class);

  @Test
  void a_completing_reversal_reports_the_fields_autra_answered_in_its_order_at_its_landing() {
    when(ids.hex(20)).thenReturn("ABCDEF1234567890ABCD");
    PixReversal landing =
        reversal(
            "rev",
            "5.50",
            PixReversalReason.MED_FRAUD,
            "fraud",
            NOW,
            NOW.plusSeconds(10),
            PixReversalStatus.COMPLETED,
            null);

    PixReversalCompletedEvent event =
        PixReversalCompletedEvent.of(landing, ORIGINAL, OWNED, "key-1", ids).orElseThrow();

    assertThat(event.eventId()).isEqualTo("01a2407f-3c10-7abc-8def-1234567890ab");
    assertThat(event.occurredAt()).isEqualTo(NOW.plusSeconds(10));
    assertThat(event.body())
        .isEqualTo(
            "{\"eventId\":\"01a2407f-3c10-7abc-8def-1234567890ab\","
                + "\"eventType\":\"pix_reversal.completed\","
                + "\"occurredAt\":\"2026-12-04T10:00:10Z\",\"tenantId\":\"tenant\","
                + "\"status\":\"COMPLETED\",\"userDocument\":\"12345678000190\","
                + "\"ownerId\":\"owner-1\",\"accountUuid\":\"bank\","
                + "\"endToEnd\":\"E00000000202612041000REVREV\",\"amount\":5.50,"
                + "\"counterpartyName\":\"Payer Name\",\"operationData\":{"
                + "\"txId\":\"TXID\",\"paidAt\":\"2026-12-04T10:00:10Z\","
                + "\"creditor\":{\"name\":\"Payer Name\",\"document\":\"12345678901\","
                + "\"bank\":\"60701190\",\"branch\":\"0001\",\"account\":\"1234567\"}}}");
  }

  @Test
  void
      an_account_with_no_feature_sends_its_document_and_owner_and_the_amount_as_the_response_does() {
    when(ids.hex(20)).thenReturn("0".repeat(20));

    PixReversalCompletedEvent event =
        PixReversalCompletedEvent.of(reversal("plain", "1E+1", NOW), ORIGINAL, LIVE, null, ids)
            .orElseThrow();

    assertThat(event.body())
        .isEqualTo(
            "{\"eventId\":\"01a2407f-1500-7000-8000-000000000000\","
                + "\"eventType\":\"pix_reversal.completed\","
                + "\"occurredAt\":\"2026-12-04T10:00:00Z\",\"tenantId\":\"tenant\","
                + "\"status\":\"COMPLETED\",\"userDocument\":\"98765432000110\","
                + "\"ownerId\":\"owner-2\",\"accountUuid\":\"bank\","
                + "\"endToEnd\":\"E00000000202612041000REVPLAIN\",\"amount\":10,"
                + "\"counterpartyName\":\"Payer Name\",\"operationData\":{"
                + "\"txId\":\"TXID\",\"paidAt\":\"2026-12-04T10:00:00Z\","
                + "\"creditor\":{\"name\":\"Payer Name\",\"document\":\"12345678901\","
                + "\"bank\":\"60701190\",\"branch\":\"0001\",\"account\":\"1234567\"}}}");
  }

  @Test
  void the_incubated_correlation_appends_the_reversal_id_and_the_key_the_client_sent() {
    when(ids.hex(20)).thenReturn("0".repeat(20));
    PixBankingAccounts.Account correlating =
        new PixBankingAccounts.Account(
            "bank",
            "tenant",
            "12345678000190",
            "owner-0001",
            Set.of(AutraIncubatingFeature.REVERSAL_CORRELATION));

    String keyed =
        PixReversalCompletedEvent.of(reversal("rev", "1", NOW), ORIGINAL, correlating, "key-1", ids)
            .orElseThrow()
            .body();
    String keyless =
        PixReversalCompletedEvent.of(reversal("rev", "1", NOW), ORIGINAL, correlating, null, ids)
            .orElseThrow()
            .body();

    assertThat(keyed)
        .endsWith("\"account\":\"1234567\"},\"reversalId\":\"rev\",\"idempotencyKey\":\"key-1\"}}");
    assertThat(keyless).endsWith("\"account\":\"1234567\"},\"reversalId\":\"rev\"}}");
  }

  @ParameterizedTest
  @EnumSource(
      value = PixReversalStatus.class,
      names = {"FAILED", "REJECTED"})
  void a_reversal_that_lands_failed_or_rejected_has_no_event_and_draws_no_identifier(
      PixReversalStatus landsAs) {
    PixReversal failing =
        reversal("f", "1", PixReversalReason.REFUND, null, NOW, NOW, landsAs, "AM04");

    assertThat(PixReversalCompletedEvent.of(failing, ORIGINAL, OWNED, "key", ids)).isEmpty();
    verifyNoInteractions(ids);
  }

  @Test
  void a_reversal_answered_completed_by_its_post_has_no_event_and_draws_no_identifier() {
    PixReversal answered = ReversalFixtures.answeredCompleted("now", "1", NOW);

    assertThat(PixReversalCompletedEvent.of(answered, ORIGINAL, OWNED, "key", ids)).isEmpty();
    verifyNoInteractions(ids);
  }

  @Test
  void the_event_occurs_at_its_landing_and_a_delivery_waits_only_until_then() {
    PixReversalCompletedEvent event =
        new PixReversalCompletedEvent("event", NOW.plusSeconds(10), "{}");

    assertThat(event.occurredBy(NOW.plusSeconds(10).minusNanos(1))).isFalse();
    assertThat(event.occurredBy(NOW.plusSeconds(10))).isTrue();
    assertThat(event.occurredBy(NOW.plusSeconds(11))).isTrue();
    assertThat(event.untilItOccursFrom(NOW)).isEqualTo(Duration.ofSeconds(10));
    assertThat(event.untilItOccursFrom(NOW.plusSeconds(10).minusNanos(1)))
        .isEqualTo(Duration.ofNanos(1));
    assertThat(event.untilItOccursFrom(NOW.plusSeconds(10))).isNull();
    assertThat(event.untilItOccursFrom(NOW.plusSeconds(11))).isNull();
  }

  @Test
  void the_payload_carries_the_stored_bytes_as_json_from_autras_webhook_agent() {
    String body = "{\"eventId\":\"e\",\"description\":\"kept\"}";
    var payload = new PixReversalCompletedEvent("e", NOW, body).payload();

    assertThat(new String(payload.body(), StandardCharsets.UTF_8)).isEqualTo(body);
    assertThat(payload.contentType()).isEqualTo("application/json");
    assertThat(payload.providerHeaders())
        .containsEntry("User-Agent", List.of("Autra-Webhooks/1.0"));
    assertThat(payload.sanitizedBody())
        .containsEntry("eventId", List.of("e"))
        .containsEntry("description", List.of("kept"));
  }

  @Test
  void the_recorded_body_withholds_the_receiver_of_the_refund_and_keeps_the_rest_readable() {
    when(ids.hex(20)).thenReturn("ABCDEF1234567890ABCD");
    PixReversal landing =
        reversal(
            "rev",
            "5.50",
            PixReversalReason.MED_FRAUD,
            "fraud",
            NOW,
            NOW.plusSeconds(10),
            PixReversalStatus.COMPLETED,
            null);

    var sanitized =
        PixReversalCompletedEvent.of(landing, ORIGINAL, OWNED, "key-1", ids)
            .orElseThrow()
            .payload()
            .sanitizedBody();

    assertThat(sanitized)
        .containsExactly(
            Map.entry("eventId", List.of("01a2407f-3c10-7abc-8def-1234567890ab")),
            Map.entry("eventType", List.of("pix_reversal.completed")),
            Map.entry("occurredAt", List.of("2026-12-04T10:00:10Z")),
            Map.entry("tenantId", List.of("tenant")),
            Map.entry("status", List.of("COMPLETED")),
            Map.entry("userDocument", List.of("12345678000190")),
            Map.entry("ownerId", List.of("owner-1")),
            Map.entry("accountUuid", List.of("bank")),
            Map.entry("endToEnd", List.of("E00000000202612041000REVREV")),
            Map.entry("amount", List.of("5.50")),
            Map.entry("counterpartyName", List.of("[redacted]")),
            Map.entry("operationData.txId", List.of("TXID")),
            Map.entry("operationData.paidAt", List.of("2026-12-04T10:00:10Z")),
            Map.entry("operationData.creditor.name", List.of("[redacted]")),
            Map.entry("operationData.creditor.document", List.of("[redacted]")),
            Map.entry("operationData.creditor.bank", List.of("[redacted]")),
            Map.entry("operationData.creditor.branch", List.of("[redacted]")),
            Map.entry("operationData.creditor.account", List.of("[redacted]")));
  }

  private static AutraJson.JsonObject payer() {
    Map<String, AutraJson> payer = new LinkedHashMap<>();
    payer.put("name", AutraJson.text("Payer Name"));
    payer.put("document", AutraJson.text("12345678901"));
    payer.put("bank", AutraJson.text("60701190"));
    payer.put("branch", AutraJson.text("0001"));
    payer.put("account", AutraJson.text("1234567"));
    return AutraJson.object(payer);
  }
}
