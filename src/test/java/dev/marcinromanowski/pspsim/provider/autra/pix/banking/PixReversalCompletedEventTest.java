package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PixReversalCompletedEventTest {
  private final IdGenerator ids = mock(IdGenerator.class);

  @Test
  void a_completing_reversal_reports_its_fields_flat_in_the_fixed_order_at_its_landing() {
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
        PixReversalCompletedEvent.of(landing, "tenant", ids).orElseThrow();

    assertThat(event.eventId()).isEqualTo("01a2407f-3c10-7abc-8def-1234567890ab");
    assertThat(event.occurredAt()).isEqualTo(NOW.plusSeconds(10));
    assertThat(event.body())
        .isEqualTo(
            "{\"eventId\":\"01a2407f-3c10-7abc-8def-1234567890ab\","
                + "\"eventType\":\"pix_reversal.completed\","
                + "\"occurredAt\":\"2026-12-04T10:00:10Z\",\"tenantId\":\"tenant\","
                + "\"status\":\"COMPLETED\",\"accountUuid\":\"bank\",\"id\":\"rev\","
                + "\"businessKey\":\"key-rev\",\"originalBusinessKey\":\"TXID\",\"amount\":5.50,"
                + "\"currency\":\"BRL\",\"reason\":\"MED_FRAUD\",\"dockReasonCode\":\"FR01\","
                + "\"description\":\"fraud\",\"createdAt\":\"2026-12-04T10:00:00Z\","
                + "\"completedAt\":\"2026-12-04T10:00:10Z\"}");
  }

  @Test
  void a_reversal_sent_without_a_description_reports_none_and_its_amount_as_the_response_does() {
    when(ids.hex(20)).thenReturn("0".repeat(20));

    PixReversalCompletedEvent event =
        PixReversalCompletedEvent.of(reversal("plain", "1E+1", NOW), "tenant", ids).orElseThrow();

    assertThat(event.body())
        .isEqualTo(
            "{\"eventId\":\"01a2407f-1500-7000-8000-000000000000\","
                + "\"eventType\":\"pix_reversal.completed\","
                + "\"occurredAt\":\"2026-12-04T10:00:00Z\",\"tenantId\":\"tenant\","
                + "\"status\":\"COMPLETED\",\"accountUuid\":\"bank\",\"id\":\"plain\","
                + "\"businessKey\":\"key-plain\",\"originalBusinessKey\":\"TXID\",\"amount\":10,"
                + "\"currency\":\"BRL\",\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                + "\"completedAt\":\"2026-12-04T10:00:00Z\"}");
  }

  @ParameterizedTest
  @EnumSource(
      value = PixReversalStatus.class,
      names = {"FAILED", "REJECTED"})
  void a_reversal_that_lands_failed_or_rejected_has_no_event_and_draws_no_identifier(
      PixReversalStatus landsAs) {
    PixReversal failing =
        reversal("f", "1", PixReversalReason.REFUND, null, NOW, NOW, landsAs, "AM04");

    assertThat(PixReversalCompletedEvent.of(failing, "tenant", ids)).isEmpty();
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
}
