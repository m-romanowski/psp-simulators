package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraErrors;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraRefusals;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.AutraPixCheckout;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiResponse;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.function.BiFunction;

public final class AutraApi {

  static final int UNAUTHORIZED_STATUS = 401;

  static final String THE_BEARER_NAMES_NO_SESSION =
      "the Authorization bearer names no access token this tenant issued, or the one it names has"
          + " expired";

  private final AutraApiExecution execution;
  private final OpenAcquiringSession openAcquiringSession;
  private final OpenCardSession openCardSession;
  private final ChargeStoredCard chargeStoredCard;
  private final PreAuthorize preAuthorize;
  private final CaptureHold captureHold;
  private final ReverseOrRelease reverseOrRelease;
  private final AutraPixCheckout pixCheckout;
  private final LookUpPayment lookUpPayment;
  private final ListPayments listPayments;

  AutraApi(
      AutraApiExecution execution,
      OpenAcquiringSession openAcquiringSession,
      OpenCardSession openCardSession,
      ChargeStoredCard chargeStoredCard,
      PreAuthorize preAuthorize,
      CaptureHold captureHold,
      ReverseOrRelease reverseOrRelease,
      AutraPixCheckout pixCheckout,
      LookUpPayment lookUpPayment,
      ListPayments listPayments) {
    this.execution = execution;
    this.openAcquiringSession = openAcquiringSession;
    this.openCardSession = openCardSession;
    this.chargeStoredCard = chargeStoredCard;
    this.preAuthorize = preAuthorize;
    this.captureHold = captureHold;
    this.reverseOrRelease = reverseOrRelease;
    this.pixCheckout = pixCheckout;
    this.lookUpPayment = lookUpPayment;
    this.listPayments = listPayments;
  }

  public AutraApiResponse token(AutraApiCall call) {
    return execution.token(call);
  }

  public AutraApiResponse initialize(AutraApiCall call) {
    return acquiring(
        call,
        (merchant, at) ->
            openAcquiringSession.handle(
                call,
                call.headers(),
                at.testRunId(),
                merchant.acquiringAccount(),
                at.now(),
                AutraSessionKind.CARD));
  }

  public AutraApiResponse pixInitialize(AutraApiCall call) {
    return acquiring(
        call, (merchant, at) -> pixCheckout.initialize(call, at, merchant.acquiringAccount()));
  }

  public AutraApiResponse pixCheckout(AutraApiCall call) {
    return acquiring(
        call, (merchant, at) -> pixCheckout.checkout(call, at, merchant.acquiringAccount()));
  }

  public AutraApiResponse cardSession(AutraApiCall call) {
    return acquiring(
        call,
        (merchant, at) ->
            openCardSession.handle(
                call, call.headers(), at.testRunId(), merchant, at.now(), at.origin()));
  }

  public AutraApiResponse sale(AutraApiCall call) {
    return acquiring(
        call,
        (merchant, at) ->
            chargeStoredCard.handle(
                call, call.headers(), at.testRunId(), merchant, at.now(), at.origin()));
  }

  public AutraApiResponse preAuthorization(AutraApiCall call) {
    return acquiring(
        call,
        (merchant, at) ->
            preAuthorize.handle(
                call, call.headers(), at.testRunId(), merchant, at.now(), at.origin()));
  }

  public AutraApiResponse capture(AutraApiCall call, String paymentId) {
    return acquiring(
        call,
        (merchant, at) ->
            captureHold.handle(
                call, call.headers(), at.testRunId(), merchant, paymentId, at.now()));
  }

  public AutraApiResponse voidPayment(AutraApiCall call, String paymentId) {
    return acquiring(
        call,
        (merchant, at) ->
            reverseOrRelease.handle(
                call, call.headers(), at.testRunId(), merchant, paymentId, at.now()));
  }

  public AutraApiResponse payment(AutraApiCall call, String paymentId) {
    return acquiring(
        call, (merchant, at) -> lookUpPayment.handle(call, at.testRunId(), merchant, paymentId));
  }

  public AutraApiResponse payments(AutraApiCall call) {
    return acquiring(
        call, (merchant, at) -> listPayments.handle(call, at.testRunId(), merchant, at.now()));
  }

  private AutraApiResponse acquiring(
      AutraApiCall call,
      BiFunction<AutraMerchant, AutraCallContext, AutraOperationResult> operation) {
    return execution.authenticated(
        call,
        AutraApi::unauthorized,
        (merchant, at) ->
            merchant.documentId() == null
                ? AutraMerchantDocument.noAcquiringMerchant()
                : operation.apply(merchant, at));
  }

  private static AutraOperationResult unauthorized() {
    return AutraOperationResult.failed(
        AutraRefusals.theCredentialWasRefused(),
        AutraBody.of(
            UNAUTHORIZED_STATUS,
            AutraErrors.envelope(AutraErrors.UNAUTHORIZED, THE_BEARER_NAMES_NO_SESSION)));
  }
}
