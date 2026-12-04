package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOffer;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.PayerSteps;
import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookNotSchedulableException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class ReceivePixCharge {
  static final ProviderId PROVIDER = ProviderId.of("autra");
  static final String NO_DECLINE =
      "A Pix Banking charge has no declined payer outcome. Leave an unpaid charge to expire.";
  static final String NO_ABANDON =
      "Leaving a Pix Banking page does not expire its charge. It remains payable until expiresAt.";
  static final String EXPIRED = "This Pix Banking charge has expired and cannot be paid.";
  static final PayerSteps STEPS =
      new PayerSteps(
          PROVIDER,
          Map.of(PayerOutcome.PAID, "the payer paid this Pix Banking charge"),
          Map.of(PayerOutcome.DECLINED, NO_DECLINE, PayerOutcome.ABANDONED, NO_ABANDON),
          "Records one incoming Pix payment, credits the full BRL amount to the banking account and queues pix_payment.received for a matching subscription. Repeating payment returns the existing result.");
  private final PixReceipts receipts;
  private final PixSubscriptions subscriptions;
  private final WebhookDispatcher dispatcher;
  private final IdGenerator ids;

  ReceivePixCharge(
      PixReceipts receipts,
      PixSubscriptions subscriptions,
      WebhookDispatcher dispatcher,
      IdGenerator ids) {
    this.receipts = receipts;
    this.subscriptions = subscriptions;
    this.dispatcher = dispatcher;
    this.ids = ids;
  }

  static HostedCompletionOffer offer(PixCharge charge, Instant now) {
    if (charge.receipt() == null && !charge.payableAt(now)) {
      return new HostedCompletionOffer.NotOffered(PROVIDER, EXPIRED);
    }
    return new HostedCompletionOffer.OfferedWithoutACard(
        PROVIDER,
        "The payer pays a Pix from their bank account. This simulator records a synthetic payer and collects no card.",
        STEPS);
  }

  HostedCompletionOutcome complete(
      HostedCompletionRequest request,
      PixCharge charge,
      PixBankingAccounts.Account account,
      Instant now) {
    if (!STEPS.offers(request.outcome())) {
      return new HostedCompletionOutcome.RefusedByTheProvider(
          STEPS.whatItHasInsteadOf(request.outcome()));
    }
    if (request.card() != null) {
      return new HostedCompletionOutcome.RefusedByTheProvider(
          "A Pix Banking payment names no card.");
    }
    if (charge.receipt() != null) {
      return new HostedCompletionOutcome.Completed(
          charge.address().encoded(), null, PayerOutcome.PAID, List.of());
    }
    if (!charge.payableAt(now)) {
      return new HostedCompletionOutcome.RefusedByTheProvider(EXPIRED);
    }
    PixReceipt receipt = PixReceipt.received(account.tenantId(), now, ids, request.askedBy());
    PixReceivedEvent event = PixReceivedEvent.of(charge, receipt);
    receipts.record(charge, receipt, event);
    List<String> jobs =
        queue(charge, event, null).stream().map(ScheduledWebhook::webhookJobId).toList();
    return new HostedCompletionOutcome.Completed(
        charge.address().encoded(), null, PayerOutcome.PAID, jobs);
  }

  List<ScheduledWebhook> schedule(WebhookScheduleRequest request, PixCharge charge) {
    String eventType = request.eventType();
    if (eventType != null
        && !eventType.isBlank()
        && !PixReceivedEvent.TYPE.equals(eventType.strip())) {
      throw new WebhookNotSchedulableException("A Pix Banking charge sends pix_payment.received.");
    }
    PixReceivedEvent event =
        receipts
            .event(request.testRunId(), charge.address())
            .orElseThrow(
                () ->
                    new WebhookNotSchedulableException(
                        "This Pix Banking charge has no received payment to deliver."));
    String reuseEventId = request.reuseEventId();
    if (reuseEventId != null
        && !reuseEventId.isBlank()
        && !reuseEventId.strip().equals(event.eventId())) {
      throw new WebhookNotSchedulableException(
          "Redelivery must reuse the eventId of this received payment.");
    }
    List<ScheduledWebhook> scheduled = queue(charge, event, request.delay());
    if (scheduled.isEmpty()) {
      throw new WebhookNotSchedulableException(
          "No enabled pix-payments subscription accepts pix_payment.received on this account.");
    }
    return scheduled;
  }

  private List<ScheduledWebhook> queue(
      PixCharge charge, PixReceivedEvent event, @Nullable Duration delay) {
    return subscriptions
        .find(charge.run(), charge.address().owner())
        .filter(PixSubscription::enabled)
        .filter(
            subscription ->
                subscription.eventTypes().contains("*")
                    || subscription.eventTypes().contains(PixReceivedEvent.TYPE))
        .map(
            subscription ->
                dispatcher
                    .schedule(
                        new WebhookDeliveryRequest(
                            PROVIDER,
                            charge.run(),
                            charge.address().owner(),
                            PixReceivedEvent.TYPE,
                            charge.address().encoded(),
                            subscription.url(),
                            event.payload(),
                            event.eventId(),
                            null,
                            delay))
                    .stream()
                    .map(
                        delivery -> new ScheduledWebhook(delivery.deliveryId(), delivery.eventId()))
                    .toList())
        .orElseGet(List::of);
  }
}
