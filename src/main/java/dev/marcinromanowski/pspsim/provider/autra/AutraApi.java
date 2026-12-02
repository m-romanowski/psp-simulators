package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import java.util.function.BiFunction;

public final class AutraApi {

  public static final ProviderId AUTRA = ProviderId.of("autra");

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
  private final CreatePixCheckout createPixCheckout;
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
      CreatePixCheckout createPixCheckout,
      LookUpPayment lookUpPayment,
      ListPayments listPayments) {
    this.execution = execution;
    this.openAcquiringSession = openAcquiringSession;
    this.openCardSession = openCardSession;
    this.chargeStoredCard = chargeStoredCard;
    this.preAuthorize = preAuthorize;
    this.captureHold = captureHold;
    this.reverseOrRelease = reverseOrRelease;
    this.createPixCheckout = createPixCheckout;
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
                call, call.headers(), at.testRunId(), merchant, at.now(), AutraSessionKind.CARD));
  }

  public AutraApiResponse pixInitialize(AutraApiCall call) {
    return acquiring(
        call,
        (merchant, at) ->
            openAcquiringSession.handle(
                call, call.headers(), at.testRunId(), merchant, at.now(), AutraSessionKind.PIX));
  }

  public AutraApiResponse pixCheckout(AutraApiCall call) {
    return acquiring(
        call,
        (merchant, at) ->
            createPixCheckout.handle(
                call, call.headers(), at.testRunId(), merchant, at.now(), at.origin()));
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
    return execution.authenticated(call, AutraApi::unauthorized, operation);
  }

  private static AutraOperationResult unauthorized() {
    return AutraOperationResult.failed(
        AutraRefusals.theCredentialWasRefused(),
        AutraBody.of(
            UNAUTHORIZED_STATUS,
            AutraErrors.envelope(AutraErrors.UNAUTHORIZED, THE_BEARER_NAMES_NO_SESSION)));
  }
}
