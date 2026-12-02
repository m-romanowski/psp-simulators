package dev.marcinromanowski.pspsim.provider.autra;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AutraApiController {

  static final String OAUTH_TOKEN = "/v1/oauth/token";

  static final String PAYMENTS = "/v1/acquiring/payments";

  static final String CARD_SESSIONS = "/v1/acquiring/card-sessions";

  static final String INITIALIZE = PAYMENTS + "/initialize";

  static final String PRE_AUTHORIZATION = PAYMENTS + "/pre-authorization";

  static final String OF_A_PAYMENT = PAYMENTS + "/{paymentId}";

  static final String PIX = "/v1/acquiring/pix";

  static final String PIX_INITIALIZE = PIX + "/initialize";

  static final String PIX_CHECKOUT = PIX + "/checkout";

  private final AutraApi api;
  private final AutraHttpResponses responses;

  AutraApiController(AutraApi api, AutraHttpResponses responses) {
    this.api = api;
    this.responses = responses;
  }

  @GetMapping(OF_A_PAYMENT)
  Object payment(HttpServletRequest request, @PathVariable String paymentId) {
    return responses.delivered(api.payment(AutraWireRequest.callOf(request), paymentId));
  }

  @GetMapping(PAYMENTS)
  Object payments(HttpServletRequest request) {
    return responses.delivered(api.payments(AutraWireRequest.callOf(request)));
  }

  @PostMapping(OAUTH_TOKEN)
  Object token(HttpServletRequest request) {
    return responses.delivered(api.token(AutraWireRequest.callOf(request)));
  }

  @PostMapping(CARD_SESSIONS)
  Object cardSession(HttpServletRequest request) {
    return responses.delivered(api.cardSession(AutraWireRequest.callOf(request)));
  }

  @PostMapping(PAYMENTS)
  Object sale(HttpServletRequest request) {
    return responses.delivered(api.sale(AutraWireRequest.callOf(request)));
  }

  @PostMapping(INITIALIZE)
  Object initialize(HttpServletRequest request) {
    return responses.delivered(api.initialize(AutraWireRequest.callOf(request)));
  }

  @PostMapping(PIX_INITIALIZE)
  Object pixInitialize(HttpServletRequest request) {
    return responses.delivered(api.pixInitialize(AutraWireRequest.callOf(request)));
  }

  @PostMapping(PIX_CHECKOUT)
  Object pixCheckout(HttpServletRequest request) {
    return responses.delivered(api.pixCheckout(AutraWireRequest.callOf(request)));
  }

  @PostMapping(PRE_AUTHORIZATION)
  Object preAuthorization(HttpServletRequest request) {
    return responses.delivered(api.preAuthorization(AutraWireRequest.callOf(request)));
  }

  @PostMapping(OF_A_PAYMENT + "/capture")
  Object capture(HttpServletRequest request, @PathVariable String paymentId) {
    return responses.delivered(api.capture(AutraWireRequest.callOf(request), paymentId));
  }

  @PostMapping(OF_A_PAYMENT + "/void")
  Object voidPayment(HttpServletRequest request, @PathVariable String paymentId) {
    return responses.delivered(api.voidPayment(AutraWireRequest.callOf(request), paymentId));
  }
}
