package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.FollowUp;
import dev.marcinromanowski.pspsim.kernel.spi.FollowUpRequest;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOffer;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.HostedPageContract;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PlacedProviderObject;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class AutraPixCheckout {
  public static final String INITIALIZE_PATH = "/v1/acquiring/pix/initialize";
  public static final String CHECKOUT_PATH = "/v1/acquiring/pix/checkout";

  private final PixCheckoutSessions sessions;
  private final CreatePixCheckout checkout;
  private final PixCheckoutOrigination origination;
  private final PixCheckoutReads reads;
  private final AutraPixPayments payments;
  private final CompletePixPayment completion;
  private final SettlePixPayment settlement;
  private final AutraCallbacks callbacks;

  AutraPixCheckout(
      PixCheckoutSessions sessions,
      CreatePixCheckout checkout,
      PixCheckoutOrigination origination,
      PixCheckoutReads reads,
      AutraPixPayments payments,
      CompletePixPayment completion,
      SettlePixPayment settlement,
      AutraCallbacks callbacks) {
    this.sessions = sessions;
    this.checkout = checkout;
    this.origination = origination;
    this.reads = reads;
    this.payments = payments;
    this.completion = completion;
    this.settlement = settlement;
    this.callbacks = callbacks;
  }

  public static List<ProviderOperation> operations() {
    return PixCheckoutDeclarations.OPERATIONS;
  }

  public static ProviderOperation initializeOperation() {
    return PixCheckoutDeclarations.OPERATIONS.getFirst();
  }

  public static DeclaredOrigination origination() {
    return PixCheckoutDeclarations.ORIGINATION;
  }

  public static HostedPageContract.AnObjectItKeepsWaiting payerObject() {
    return new HostedPageContract.AnObjectItKeepsWaiting(
        PixCheckoutDeclarations.A_PIX_CHECKOUT.asThisProviderNamesIt(), false);
  }

  public static String financialTransactionEventType() {
    return AutraPixEvent.FINANCIAL_TRANSACTION.eventType();
  }

  public AutraOperationResult initialize(
      AutraApiCall call, AutraCallContext context, AutraAcquiringAccount account) {
    return sessions.initialize(call, context, account);
  }

  public AutraOperationResult checkout(
      AutraApiCall call, AutraCallContext context, AutraAcquiringAccount account) {
    return checkout.handle(
        call, call.headers(), context.testRunId(), account, context.now(), context.origin());
  }

  public OriginationOutcome originate(OriginationRequest request) {
    return origination.originate(request);
  }

  public Optional<ProviderObjectState> state(TestRunId run, String id, Instant now) {
    return reads.state(run, id, now);
  }

  public List<ProviderObjectState> states(TestRunId run, List<String> ids, Instant now) {
    return reads.states(run, ids, now);
  }

  public Optional<ProviderObjectCursor> placeOf(TestRunId run, String id) {
    return payments.placeOf(run, id);
  }

  public List<PlacedProviderObject> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit, Instant now) {
    return reads.newestFirst(run, after, limit, now);
  }

  public HostedCompletionOffer hostedCompletion(TestRunId run, String id, Instant now) {
    return completion.offer(run, id, now);
  }

  public HostedCompletionOutcome complete(HostedCompletionRequest request, Instant now) {
    return completion.complete(request, now);
  }

  public List<FollowUp> followUps(TestRunId run, String id, Instant now) {
    return settlement.offeredOn(run, id, now);
  }

  public List<ScheduledWebhook> followUp(FollowUpRequest request, Instant now) {
    return settlement.perform(request, now);
  }

  public List<ScheduledWebhook> schedule(WebhookScheduleRequest request, Instant now) {
    return callbacks.schedule(request, now);
  }

  public int clear(TestRunId run) {
    return payments.clear(run);
  }

  public int clearAll() {
    return payments.clearAll();
  }
}
