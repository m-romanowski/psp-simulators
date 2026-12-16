package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookNotSchedulableException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class PixReversalWebhooks {
  static final String ANOTHER_TYPE = "A Pix Banking reversal sends pix_reversal.completed.";
  static final String NO_EVENT = "This Pix Banking reversal has no completed event to deliver.";
  static final String ANSWERED_COMPLETED =
      "This Pix Banking reversal was answered COMPLETED by its POST, which is its confirmation, so no pix_reversal.completed follows it.";
  static final String NOT_LANDED =
      "This Pix Banking reversal has not completed yet, so its pix_reversal.completed cannot be delivered.";
  static final String ANOTHER_EVENT =
      "Redelivery must reuse the eventId of this completed reversal.";
  static final String NO_RECIPIENT =
      "No enabled pix-payments subscription accepts pix_reversal.completed on this account.";
  private final PixReversals reversals;
  private final PixWebhookQueue queue;

  PixReversalWebhooks(PixReversals reversals, PixWebhookQueue queue) {
    this.reversals = reversals;
    this.queue = queue;
  }

  List<ScheduledWebhook> completed(
      PixReversal reversal,
      PixBankingAccounts.Account account,
      PixReversalCompletedEvent event,
      Instant now) {
    reversals.record(reversal.run(), reversal.address(), event);
    return scheduled(reversal, account, event, event.untilItOccursFrom(now));
  }

  List<ScheduledWebhook> schedule(
      WebhookScheduleRequest request,
      PixReversal reversal,
      PixBankingAccounts.Account account,
      Instant now) {
    String eventType = request.eventType();
    if (eventType != null
        && !eventType.isBlank()
        && !PixReversalCompletedEvent.TYPE.equals(eventType.strip())) {
      throw new WebhookNotSchedulableException(ANOTHER_TYPE);
    }
    if (reversal.answeredCompleted()) {
      throw new WebhookNotSchedulableException(ANSWERED_COMPLETED);
    }
    PixReversalCompletedEvent event =
        reversals
            .event(request.testRunId(), reversal.address())
            .orElseThrow(() -> new WebhookNotSchedulableException(NO_EVENT));
    if (!event.occurredBy(now)) {
      throw new WebhookNotSchedulableException(NOT_LANDED);
    }
    String reuseEventId = request.reuseEventId();
    if (reuseEventId != null
        && !reuseEventId.isBlank()
        && !reuseEventId.strip().equals(event.eventId())) {
      throw new WebhookNotSchedulableException(ANOTHER_EVENT);
    }
    List<ScheduledWebhook> scheduled = scheduled(reversal, account, event, request.delay());
    if (scheduled.isEmpty()) {
      throw new WebhookNotSchedulableException(NO_RECIPIENT);
    }
    return scheduled;
  }

  private List<ScheduledWebhook> scheduled(
      PixReversal reversal,
      PixBankingAccounts.Account account,
      PixReversalCompletedEvent event,
      @Nullable Duration delay) {
    return queue.queued(
        reversal.run(),
        reversal.address().owner(),
        account,
        PixReversalCompletedEvent.TYPE,
        reversal.address().encoded(),
        event.eventId(),
        event.payload(),
        delay);
  }
}
