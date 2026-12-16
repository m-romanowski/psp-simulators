package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOffer;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookNotSchedulableException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDelivery;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class ReceivePixChargeTest {
  static final TestRunId RUN = TestRunId.of("receive-unit");
  static final Instant NOW = Instant.parse("2026-12-04T10:00:00.123456789Z");
  static final PixChargeAddress ADDRESS = new PixChargeAddress("owner", "bank", "charge");
  static final PixCharge CHARGE =
      new PixCharge(
          RUN,
          ADDRESS,
          "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
          "key",
          new BigDecimal("20.00"),
          60,
          NOW.minusSeconds(1),
          NOW.plusSeconds(60),
          "https://simulator.example/pay",
          "fingerprint",
          "original",
          ObjectOrigin.PROVIDER_API,
          null,
          List.of());
  private final PixReceipts receipts = mock(PixReceipts.class);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final WebhookDispatcher dispatcher = mock(WebhookDispatcher.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final ReceivePixCharge receive =
      new ReceivePixCharge(receipts, new PixWebhookQueue(subscriptions, dispatcher), ids);

  @BeforeEach
  void randomValues() {
    when(ids.hex(20)).thenReturn("abcdef1234567890abcd");
    when(ids.hex(11)).thenReturn("abcdef12345");
  }

  @Test
  void payment_records_an_immutable_receipt_and_event_even_without_subscription() {
    var result = receive.complete(request(PayerOutcome.PAID, null), CHARGE, account(), NOW);
    assertThat(result)
        .isEqualTo(
            new HostedCompletionOutcome.Completed(
                ADDRESS.encoded(), null, PayerOutcome.PAID, List.of()));
    var receipt = ArgumentCaptor.forClass(PixReceipt.class);
    var event = ArgumentCaptor.forClass(PixReceivedEvent.class);
    verify(receipts).record(eq(CHARGE), receipt.capture(), event.capture());
    assertThat(receipt.getValue().paidAt()).isEqualTo(Instant.parse("2026-12-04T10:00:00.123456Z"));
    assertThat(receipt.getValue().origin()).isEqualTo(ObjectOrigin.CONTROL_API);
    assertThat(receipt.getValue().tenantId()).isEqualTo("tenant");
    assertThat(receipt.getValue().endToEnd()).isEqualTo("E00000000202612041000ABCDEF12345");
    UUID eventId = UUID.fromString(receipt.getValue().eventId());
    assertThat(eventId.version()).isEqualTo(7);
    assertThat(eventId.variant()).isEqualTo(2);
    assertThat(Long.parseLong(eventId.toString().substring(0, 13).replace("-", ""), 16))
        .isEqualTo(NOW.toEpochMilli());
    assertThat(event.getValue().eventId()).isEqualTo(receipt.getValue().eventId());
    assertThat(event.getValue().occurredAt()).isEqualTo(receipt.getValue().paidAt());
    var body = AutraJsonReader.objectIn(event.getValue().body()).orElseThrow().flatten();
    assertThat(body)
        .containsEntry("eventType", List.of("pix_payment.received"))
        .containsEntry("status", List.of("RECEIVED"))
        .containsEntry("accountUuid", List.of("bank"))
        .containsEntry("tenantId", List.of("tenant"))
        .containsEntry("amount", List.of("20.00"))
        .containsEntry("operationData.txId", List.of(CHARGE.txId()))
        .containsEntry("operationData.entryMode", List.of("QR_CODE_DYNAMIC"))
        .containsEntry("operationData.paidAt", List.of(receipt.getValue().paidAt().toString()));
    assertThat(event.getValue().payload().sanitizedBody())
        .containsEntry("counterpartyName", List.of("[redacted]"))
        .containsEntry("operationData.payer.document", List.of("[redacted]"));
    assertThat(new String(event.getValue().payload().body(), StandardCharsets.UTF_8))
        .isEqualTo(event.getValue().body());
    assertThat(event.getValue().body())
        .isEqualTo(
            "{\"eventId\":\"01a2407f-157b-7abc-8def-1234567890ab\","
                + "\"eventType\":\"pix_payment.received\","
                + "\"occurredAt\":\"2026-12-04T10:00:00.123456Z\","
                + "\"tenantId\":\"tenant\",\"status\":\"RECEIVED\",\"accountUuid\":\"bank\","
                + "\"endToEnd\":\"E00000000202612041000ABCDEF12345\",\"amount\":20.00,"
                + "\"counterpartyName\":\"Simulator Payer\","
                + "\"operationData\":{\"txId\":\"ABCDEFGHIJKLMNOPQRSTUVWXYZ\","
                + "\"entryMode\":\"QR_CODE_DYNAMIC\",\"paidAt\":\"2026-12-04T10:00:00.123456Z\","
                + "\"payer\":{\"name\":\"Simulator Payer\",\"document\":\"00000000000\","
                + "\"bank\":\"00000000\",\"branch\":\"0001\",\"account\":\"00000001\"}}}");
    verifyNoInteractions(dispatcher);
  }

  @ParameterizedTest
  @EnumSource(
      value = PayerOutcome.class,
      names = {"DECLINED", "ABANDONED"})
  void unsupported_outcomes_change_nothing(PayerOutcome outcome) {
    assertThat(receive.complete(request(outcome, null), CHARGE, account(), NOW))
        .isEqualTo(
            new HostedCompletionOutcome.RefusedByTheProvider(
                ReceivePixCharge.STEPS.whatItHasInsteadOf(outcome)));
    verifyNoInteractions(receipts, dispatcher);
  }

  @Test
  void cards_are_refused_and_the_expiry_boundary_is_not_payable() {
    assertThat(receive.complete(request(PayerOutcome.PAID, "card"), CHARGE, account(), NOW))
        .isEqualTo(
            new HostedCompletionOutcome.RefusedByTheProvider(
                "A Pix Banking payment names no card."));
    assertThat(
            receive.complete(
                request(PayerOutcome.PAID, null), CHARGE, account(), CHARGE.expiresAt()))
        .isEqualTo(new HostedCompletionOutcome.RefusedByTheProvider(ReceivePixCharge.EXPIRED));
    assertThat(ReceivePixCharge.offer(CHARGE, CHARGE.expiresAt()))
        .isInstanceOf(HostedCompletionOffer.NotOffered.class);
    assertThat(ReceivePixCharge.offer(CHARGE, NOW))
        .isInstanceOf(HostedCompletionOffer.OfferedWithoutACard.class);
    verifyNoInteractions(receipts, dispatcher);
  }

  @Test
  void a_run_clock_past_the_years_an_end_to_end_names_records_no_payment() {
    Instant tenThousand = Instant.parse("+10000-01-01T00:00:00Z");
    PixCharge payable =
        new PixCharge(
            RUN,
            ADDRESS,
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
            "key",
            new BigDecimal("20.00"),
            60,
            tenThousand.minusSeconds(1),
            tenThousand.plusSeconds(60),
            "https://simulator.example/pay",
            "fingerprint",
            "original",
            ObjectOrigin.PROVIDER_API,
            null,
            List.of());

    assertThat(receive.complete(request(PayerOutcome.PAID, null), payable, account(), tenThousand))
        .isEqualTo(
            new HostedCompletionOutcome.RefusedByTheProvider(
                "A Pix endToEnd names a four-digit year, so a payment is recorded only while the"
                    + " run clock reads 1970 through 9999."));
    assertThat(
            receive.complete(
                request(PayerOutcome.PAID, null),
                payable,
                account(),
                Instant.parse("9999-12-31T23:59:59.999999999Z")))
        .isInstanceOf(HostedCompletionOutcome.Completed.class);
    verify(receipts, times(1)).record(any(), any(), any());
  }

  @Test
  void completed_payment_stays_completed_after_expiry_and_repeats_without_side_effects() {
    PixReceipt receipt = PixReceipt.received("tenant", NOW, ids, ObjectOrigin.UI);
    PixCharge paid = CHARGE.received(receipt);
    assertThat(
            receive.complete(
                request(PayerOutcome.PAID, null), paid, account(), NOW.plusSeconds(600)))
        .isEqualTo(
            new HostedCompletionOutcome.Completed(
                ADDRESS.encoded(), null, PayerOutcome.PAID, List.of()));
    assertThat(ReceivePixCharge.offer(paid, NOW.plusSeconds(600)))
        .isInstanceOf(HostedCompletionOffer.OfferedWithoutACard.class);
    assertThat(paid.statusAt(NOW.minusSeconds(1))).isEqualTo("COMPLETED");
    assertThat(paid.statusAt(NOW.plusSeconds(600))).isEqualTo("COMPLETED");
    assertThat(paid.payableAt(NOW)).isFalse();
    var state = paid.stateAt(NOW.plusSeconds(600));
    assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(state.updatedAt()).isEqualTo(receipt.paidAt());
    assertThat(state.ledger().operations())
        .singleElement()
        .satisfies(
            op -> {
              assertThat(op.amount().number()).contains(new BigDecimal("20.00"));
              assertThat(op.at()).isEqualTo(receipt.paidAt());
              assertThat(op.nativeStatus()).isEqualTo("RECEIVED");
            });
    assertThat(state.relatedObjects())
        .containsEntry("endToEnd", receipt.endToEnd())
        .containsEntry("eventId", receipt.eventId())
        .containsEntry("paidAt", receipt.paidAt().toString());
    assertThat(paid.withOriginalResponse("replayed").receipt()).isEqualTo(receipt);
    verifyNoInteractions(receipts, dispatcher);
  }

  @ParameterizedTest
  @ValueSource(strings = {"*", "pix_payment.received"})
  void matching_subscription_sends_the_saved_event(String filter) {
    when(subscriptions.find(RUN, "owner")).thenReturn(Optional.of(subscription(true, filter)));
    WebhookDelivery delivery = mock(WebhookDelivery.class);
    when(delivery.deliveryId()).thenReturn("job");
    when(delivery.eventId()).thenReturn("event");
    when(dispatcher.schedule(any())).thenReturn(List.of(delivery));
    assertThat(receive.complete(request(PayerOutcome.PAID, null), CHARGE, account(), NOW))
        .isEqualTo(
            new HostedCompletionOutcome.Completed(
                ADDRESS.encoded(), null, PayerOutcome.PAID, List.of("job")));
    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().provider()).isEqualTo(ReceivePixCharge.PROVIDER);
    assertThat(sent.getValue().merchantId()).isEqualTo("owner");
    assertThat(sent.getValue().testRunId()).isEqualTo(RUN);
    assertThat(sent.getValue().providerObjectId()).isEqualTo(ADDRESS.encoded());
    assertThat(sent.getValue().targetUrl()).isEqualTo("https://merchant.example/callback");
    assertThat(sent.getValue().eventType()).isEqualTo("pix_payment.received");
    assertThat(sent.getValue().retryPlan()).isNull();
    assertThat(sent.getValue().delay()).isNull();
  }

  @Test
  void disabled_and_unmatched_subscriptions_do_not_prevent_payment() {
    for (PixSubscription sub :
        List.of(subscription(false, "*"), subscription(true, "pix_reversal.completed"))) {
      when(subscriptions.find(RUN, "owner")).thenReturn(Optional.of(sub));
      assertThat(receive.complete(request(PayerOutcome.PAID, null), CHARGE, account(), NOW))
          .isInstanceOf(HostedCompletionOutcome.Completed.class);
    }
    verifyNoInteractions(dispatcher);
  }

  @Test
  void redelivery_requires_a_receipt_matching_id_and_current_subscription() {
    assertThatThrownBy(() -> receive.schedule(schedule(null, null), CHARGE, account()))
        .isInstanceOf(WebhookNotSchedulableException.class);
    var event =
        PixReceivedEvent.of(CHARGE, PixReceipt.received("tenant", NOW, ids, ObjectOrigin.UI));
    when(receipts.event(RUN, ADDRESS)).thenReturn(Optional.of(event));
    assertThatThrownBy(
            () -> receive.schedule(schedule("acquiring.payout", null), CHARGE, account()))
        .isInstanceOf(WebhookNotSchedulableException.class);
    assertThatThrownBy(() -> receive.schedule(schedule(null, "other"), CHARGE, account()))
        .isInstanceOf(WebhookNotSchedulableException.class);
    assertThatThrownBy(() -> receive.schedule(schedule(null, null), CHARGE, account()))
        .isInstanceOf(WebhookNotSchedulableException.class);
    when(subscriptions.find(RUN, "owner")).thenReturn(Optional.of(subscription(true, "*")));
    WebhookDelivery delivery = mock(WebhookDelivery.class);
    when(delivery.deliveryId()).thenReturn("new-job");
    when(delivery.eventId()).thenReturn(event.eventId());
    when(dispatcher.schedule(any())).thenReturn(List.of(delivery));
    assertThat(
            receive.schedule(schedule("pix_payment.received", event.eventId()), CHARGE, account()))
        .singleElement()
        .satisfies(job -> assertThat(job.webhookJobId()).isEqualTo("new-job"));
    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().eventId()).isEqualTo(event.eventId());
    assertThat(sent.getValue().payload().body()).isEqualTo(event.payload().body());
    assertThat(sent.getValue().delay()).isEqualTo(Duration.ofSeconds(10));
    verify(receipts, never()).record(any(), any(), any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", " pix_payment.received "})
  void optional_delivery_fields_treat_blank_as_omitted_and_strip_outer_whitespace(String type) {
    var event =
        PixReceivedEvent.of(CHARGE, PixReceipt.received("tenant", NOW, ids, ObjectOrigin.UI));
    when(receipts.event(RUN, ADDRESS)).thenReturn(Optional.of(event));
    when(subscriptions.find(RUN, "owner")).thenReturn(Optional.of(subscription(true, "*")));
    var job = mock(WebhookDelivery.class);
    when(job.deliveryId()).thenReturn("job");
    when(job.eventId()).thenReturn(event.eventId());
    when(dispatcher.schedule(any())).thenReturn(List.of(job));
    String reuse = type.isBlank() ? type : " " + event.eventId() + " ";
    assertThat(receive.schedule(schedule(type, reuse), CHARGE, account()))
        .singleElement()
        .satisfies(sent -> assertThat(sent.eventId()).isEqualTo(event.eventId()));
  }

  @Test
  void uuid_timestamp_rejects_unrepresentable_times() {
    for (Instant time :
        List.of(
            Instant.EPOCH.minusSeconds(1),
            Instant.ofEpochMilli(0x1000000000000L),
            Instant.parse("+10000-01-01T00:00:00Z"))) {
      assertThatThrownBy(() -> PixReceipt.received("tenant", time, ids, ObjectOrigin.UI))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage(
              "The payment time must fit a UUID v7 timestamp and a four-digit Pix year, from"
                  + " 1970 through 9999.");
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"1970-01-01T00:00:00Z", "9999-12-31T23:59:59.999999Z"})
  void supported_clock_boundaries_produce_a_fixed_length_end_to_end_and_uuid_v7(String value) {
    Instant now = Instant.parse(value);
    var receipt = PixReceipt.received("tenant", now, ids, ObjectOrigin.UI);
    assertThat(receipt.paidAt()).isEqualTo(now);
    assertThat(receipt.endToEnd()).hasSize(32);
    UUID uuid = UUID.fromString(receipt.eventId());
    assertThat(uuid.version()).isEqualTo(7);
    assertThat(Long.parseLong(uuid.toString().substring(0, 13).replace("-", ""), 16))
        .isEqualTo(now.toEpochMilli());
  }

  private static HostedCompletionRequest request(PayerOutcome outcome, String card) {
    return new HostedCompletionRequest(
        RUN, ADDRESS.encoded(), outcome, card, ObjectOrigin.CONTROL_API);
  }

  private static PixBankingAccounts.Account account() {
    return new PixBankingAccounts.Account(
        "bank", "tenant", "12345678000190", "owner-0001", Set.of());
  }

  private static PixSubscription subscription(boolean enabled, String filter) {
    return new PixSubscription(
        "sub", "tenant", "https://merchant.example/callback", List.of(filter), enabled, NOW, NOW);
  }

  private static WebhookScheduleRequest schedule(String type, String id) {
    return new WebhookScheduleRequest(
        RUN, ADDRESS.encoded(), type, id, Duration.ofSeconds(10), ObjectOrigin.CONTROL_API);
  }
}
