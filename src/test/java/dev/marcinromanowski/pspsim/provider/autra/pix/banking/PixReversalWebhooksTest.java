package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.RUN;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookNotSchedulableException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDelivery;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class PixReversalWebhooksTest {
  private static final PixReversal REVERSAL = reversal("rev", "5", NOW);
  private static final PixReversalCompletedEvent EVENT =
      new PixReversalCompletedEvent("event", NOW, "{\"eventId\":\"event\"}");
  private static final PixBankingAccounts.Account FILTERING =
      new PixBankingAccounts.Account(
          "bank",
          "tenant",
          "12345678000190",
          "owner-0001",
          Set.of(AutraIncubatingFeature.REVERSAL_EVENT_FILTER));
  private static final PixBankingAccounts.Account LIVE =
      new PixBankingAccounts.Account("bank", "tenant", "12345678000190", "owner-0001", Set.of());
  private final PixReversals reversals = mock(PixReversals.class);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final WebhookDispatcher dispatcher = mock(WebhookDispatcher.class);
  private final PixReversalWebhooks webhooks =
      new PixReversalWebhooks(reversals, new PixWebhookQueue(subscriptions, dispatcher));

  @ParameterizedTest
  @ValueSource(strings = {"*", "pix_reversal.completed"})
  void a_completed_reversal_stores_its_event_and_queues_it_for_a_matching_subscription(
      String filter) {
    subscribed(true, filter);
    delivering("job");

    assertThat(webhooks.completed(REVERSAL, FILTERING, EVENT, NOW))
        .containsExactly(new ScheduledWebhook("job", "event"));

    verify(reversals).record(RUN, REVERSAL.address(), EVENT);
    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().provider()).isEqualTo(ReceivePixCharge.PROVIDER);
    assertThat(sent.getValue().testRunId()).isEqualTo(RUN);
    assertThat(sent.getValue().merchantId()).isEqualTo("owner");
    assertThat(sent.getValue().eventType()).isEqualTo("pix_reversal.completed");
    assertThat(sent.getValue().providerObjectId()).isEqualTo(REVERSAL.address().encoded());
    assertThat(sent.getValue().targetUrl()).isEqualTo("https://merchant.example/callback");
    assertThat(sent.getValue().eventId()).isEqualTo("event");
    assertThat(sent.getValue().payload().body())
        .isEqualTo(EVENT.body().getBytes(StandardCharsets.UTF_8));
    assertThat(sent.getValue().retryPlan()).isNull();
    assertThat(sent.getValue().delay()).isNull();
  }

  @Test
  void without_the_incubated_filter_only_a_wildcard_subscription_receives_the_event() {
    subscribed(true, "pix_reversal.completed");

    assertThat(webhooks.completed(REVERSAL, LIVE, EVENT, NOW)).isEmpty();
    verifyNoInteractions(dispatcher);

    subscribed(true, "*");
    delivering("job");
    assertThat(webhooks.completed(REVERSAL, LIVE, EVENT, NOW))
        .containsExactly(new ScheduledWebhook("job", "event"));
  }

  @Test
  void redelivery_without_the_incubated_filter_finds_no_recipient_in_an_explicit_subscription() {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));
    subscribed(true, "pix_reversal.completed");

    assertThatThrownBy(() -> webhooks.schedule(request(null, null), REVERSAL, LIVE, NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage(
            "No enabled pix-payments subscription accepts pix_reversal.completed on this account.");
    verifyNoInteractions(dispatcher);
  }

  @Test
  void a_reversal_landing_later_is_delivered_at_its_landing() {
    subscribed(true, "*");
    delivering("job");

    webhooks.completed(
        REVERSAL,
        FILTERING,
        new PixReversalCompletedEvent("event", NOW.plusSeconds(5), EVENT.body()),
        NOW);

    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().delay()).isEqualTo(Duration.ofSeconds(5));
  }

  @Test
  void no_subscription_a_disabled_one_or_another_filter_still_stores_the_event_and_sends_nothing() {
    assertThat(webhooks.completed(REVERSAL, FILTERING, EVENT, NOW)).isEmpty();
    for (PixSubscription subscription :
        List.of(subscription(false, "*"), subscription(true, "pix_payment.received"))) {
      when(subscriptions.find(RUN, "owner")).thenReturn(Optional.of(subscription));
      assertThat(webhooks.completed(REVERSAL, FILTERING, EVENT, NOW)).isEmpty();
    }
    verify(reversals, times(3)).record(RUN, REVERSAL.address(), EVENT);
    verifyNoInteractions(dispatcher);
  }

  @Test
  void redelivery_queues_the_stored_event_again_with_the_requested_delay() {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));
    subscribed(true, "*");
    delivering("new-job");

    assertThat(
            webhooks.schedule(request("pix_reversal.completed", "event"), REVERSAL, FILTERING, NOW))
        .containsExactly(new ScheduledWebhook("new-job", "event"));

    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().eventId()).isEqualTo("event");
    assertThat(sent.getValue().payload().body())
        .isEqualTo(EVENT.body().getBytes(StandardCharsets.UTF_8));
    assertThat(sent.getValue().delay()).isEqualTo(Duration.ofSeconds(10));
    verify(reversals, never()).record(any(), any(), any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", " pix_reversal.completed "})
  void blank_optional_fields_are_omitted_and_outer_whitespace_is_stripped(String type) {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));
    subscribed(true, "*");
    delivering("job");
    String reuse = type.isBlank() ? type : " event ";

    assertThat(webhooks.schedule(request(type, reuse), REVERSAL, FILTERING, NOW)).hasSize(1);
    assertThat(webhooks.schedule(request(null, null), REVERSAL, FILTERING, NOW)).hasSize(1);
  }

  @Test
  void another_event_type_is_refused_before_the_event_is_read() {
    assertThatThrownBy(
            () ->
                webhooks.schedule(request("pix_payment.received", null), REVERSAL, FILTERING, NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage("A Pix Banking reversal sends pix_reversal.completed.");
    verifyNoInteractions(reversals, dispatcher);
  }

  @Test
  void a_reversal_answered_completed_by_its_post_is_refused_before_its_event_is_read() {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));

    assertThatThrownBy(
            () ->
                webhooks.schedule(
                    request("pix_reversal.completed", null),
                    ReversalFixtures.answeredCompleted("rev", "5", NOW),
                    FILTERING,
                    NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage(
            "This Pix Banking reversal was answered COMPLETED by its POST, which is its"
                + " confirmation, so no pix_reversal.completed follows it.");
    verifyNoInteractions(reversals, dispatcher);
  }

  @Test
  void a_reversal_without_an_event_is_refused() {
    assertThatThrownBy(() -> webhooks.schedule(request(null, null), REVERSAL, FILTERING, NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage("This Pix Banking reversal has no completed event to deliver.");
    verifyNoInteractions(dispatcher);
  }

  @Test
  void a_request_before_the_landing_is_refused_and_one_at_the_landing_is_admitted() {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));
    subscribed(true, "*");
    delivering("job");

    assertThatThrownBy(
            () -> webhooks.schedule(request(null, null), REVERSAL, FILTERING, NOW.minusNanos(1)))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage(
            "This Pix Banking reversal has not completed yet, so its pix_reversal.completed"
                + " cannot be delivered.");
    verifyNoInteractions(dispatcher);
    assertThat(webhooks.schedule(request(null, null), REVERSAL, FILTERING, NOW)).hasSize(1);
  }

  @Test
  void another_event_id_is_refused() {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));
    subscribed(true, "*");

    assertThatThrownBy(() -> webhooks.schedule(request(null, "other"), REVERSAL, FILTERING, NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage("Redelivery must reuse the eventId of this completed reversal.");
    verifyNoInteractions(dispatcher);
  }

  @Test
  void no_current_recipient_is_refused() {
    when(reversals.event(RUN, REVERSAL.address())).thenReturn(Optional.of(EVENT));
    subscribed(true, "pix_payment.received");

    assertThatThrownBy(() -> webhooks.schedule(request(null, null), REVERSAL, FILTERING, NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage(
            "No enabled pix-payments subscription accepts pix_reversal.completed on this account.");
    verifyNoInteractions(dispatcher);
  }

  private void subscribed(boolean enabled, String filter) {
    when(subscriptions.find(RUN, "owner")).thenReturn(Optional.of(subscription(enabled, filter)));
  }

  private void delivering(String job) {
    WebhookDelivery delivery = mock(WebhookDelivery.class);
    when(delivery.deliveryId()).thenReturn(job);
    when(delivery.eventId()).thenReturn("event");
    when(dispatcher.schedule(any())).thenReturn(List.of(delivery));
  }

  private static PixSubscription subscription(boolean enabled, String filter) {
    return new PixSubscription(
        "sub", "tenant", "https://merchant.example/callback", List.of(filter), enabled, NOW, NOW);
  }

  private static WebhookScheduleRequest request(String type, String reuse) {
    return new WebhookScheduleRequest(
        RUN,
        REVERSAL.address().encoded(),
        type,
        reuse,
        Duration.ofSeconds(10),
        ObjectOrigin.CONTROL_API);
  }
}
