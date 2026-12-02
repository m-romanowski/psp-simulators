package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.AutraPixCheckout;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AutraPixCheckoutApiController {
  private final AutraApi api;
  private final AutraHttpResponses responses;

  AutraPixCheckoutApiController(AutraApi api, AutraHttpResponses responses) {
    this.api = api;
    this.responses = responses;
  }

  @PostMapping(AutraPixCheckout.INITIALIZE_PATH)
  Object pixInitialize(HttpServletRequest request) {
    return responses.delivered(api.pixInitialize(AutraWireRequest.callOf(request)));
  }

  @PostMapping(AutraPixCheckout.CHECKOUT_PATH)
  Object pixCheckout(HttpServletRequest request) {
    return responses.delivered(api.pixCheckout(AutraWireRequest.callOf(request)));
  }
}
