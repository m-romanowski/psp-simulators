package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.credentials.Redaction;
import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class PixWebhookQueue {
  private final PixSubscriptions subscriptions;
  private final WebhookDispatcher dispatcher;

  PixWebhookQueue(PixSubscriptions subscriptions, WebhookDispatcher dispatcher) {
    this.subscriptions = subscriptions;
    this.dispatcher = dispatcher;
  }

  static WebhookPayload payloadOf(String body) {
    return new WebhookPayload(
        AutraFields.JSON,
        Map.of("User-Agent", List.of("Autra-Webhooks/1.0")),
        body.getBytes(StandardCharsets.UTF_8),
        Redaction.redact(
            AutraJsonReader.objectIn(body).orElseThrow().flatten(),
            AutraFields.SENSITIVE_DELIVERY_FIELDS));
  }

  List<ScheduledWebhook> queued(
      TestRunId run,
      String owner,
      String eventType,
      String address,
      String eventId,
      WebhookPayload payload,
      @Nullable Duration delay) {
    return subscriptions
        .find(run, owner)
        .filter(PixSubscription::enabled)
        .filter(
            subscription ->
                subscription.eventTypes().contains("*")
                    || subscription.eventTypes().contains(eventType))
        .map(
            subscription ->
                dispatcher
                    .schedule(
                        new WebhookDeliveryRequest(
                            ReceivePixCharge.PROVIDER,
                            run,
                            owner,
                            eventType,
                            address,
                            subscription.url(),
                            payload,
                            eventId,
                            null,
                            delay))
                    .stream()
                    .map(
                        delivery -> new ScheduledWebhook(delivery.deliveryId(), delivery.eventId()))
                    .toList())
        .orElseGet(List::of);
  }
}
