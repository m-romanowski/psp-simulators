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
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
  static final String NO_END_TO_END_YEAR =
      "A Pix endToEnd names a four-digit year, so a payment is recorded only while the run clock"
          + " reads 1970 through 9999.";

  private final PixReceipts receipts;
  private final PixWebhookQueue queue;
  private final IdGenerator ids;

  ReceivePixCharge(PixReceipts receipts, PixWebhookQueue queue, IdGenerator ids) {
    this.receipts = receipts;
    this.queue = queue;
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
    if (!PixEndToEnd.fits(now.truncatedTo(ChronoUnit.MICROS))) {
      return new HostedCompletionOutcome.RefusedByTheProvider(NO_END_TO_END_YEAR);
    }
    PixReceipt receipt = PixReceipt.received(account.tenantId(), now, ids, request.askedBy());
    PixReceivedEvent event = PixReceivedEvent.of(charge, receipt);
    receipts.record(charge, receipt, event);
    List<String> jobs =
        scheduled(charge, account, event, null).stream()
            .map(ScheduledWebhook::webhookJobId)
            .toList();
    return new HostedCompletionOutcome.Completed(
        charge.address().encoded(), null, PayerOutcome.PAID, jobs);
  }

  List<ScheduledWebhook> schedule(
      WebhookScheduleRequest request, PixCharge charge, PixBankingAccounts.Account account) {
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
    List<ScheduledWebhook> scheduled = scheduled(charge, account, event, request.delay());
    if (scheduled.isEmpty()) {
      throw new WebhookNotSchedulableException(
          "No enabled pix-payments subscription accepts pix_payment.received on this account.");
    }
    return scheduled;
  }

  private List<ScheduledWebhook> scheduled(
      PixCharge charge,
      PixBankingAccounts.Account account,
      PixReceivedEvent event,
      @Nullable Duration delay) {
    return queue.queued(
        charge.run(),
        charge.address().owner(),
        account,
        PixReceivedEvent.TYPE,
        charge.address().encoded(),
        event.eventId(),
        event.payload(),
        delay);
  }
}
