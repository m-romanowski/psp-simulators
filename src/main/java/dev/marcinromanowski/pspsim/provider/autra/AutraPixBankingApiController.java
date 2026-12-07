package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AutraPixBankingApiController {
  private final AutraApiExecution execution;
  private final AutraPixBanking banking;
  private final AutraHttpResponses responses;

  AutraPixBankingApiController(
      AutraApiExecution execution, AutraPixBanking banking, AutraHttpResponses responses) {
    this.execution = execution;
    this.banking = banking;
    this.responses = responses;
  }

  @PostMapping(AutraPixBanking.IMMEDIATE_PATH)
  Object createCharge(HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.createCharge(call, context)));
  }

  @GetMapping(AutraPixBanking.CHARGE_PATH)
  Object getCharge(@PathVariable String id, HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.getCharge(call, id, context)));
  }

  @PostMapping(AutraPixBanking.REVERSALS_PATH)
  Object createReversal(HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.createReversal(call, context)));
  }

  @GetMapping(AutraPixBanking.REVERSAL_PATH)
  Object getReversal(@PathVariable String id, HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.getReversal(call, id, context)));
  }

  @GetMapping(AutraPixBanking.REVERSALS_PATH)
  Object listReversals(HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.listReversals(call, context)));
  }

  @PutMapping(AutraPixBanking.WEBHOOK_PATH)
  Object putSubscription(@PathVariable String domain, HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.putSubscription(call, domain, context)));
  }

  @GetMapping(AutraPixBanking.PIX_KEYS_PATH)
  Object listKeys(@PathVariable String accountId, HttpServletRequest request) {
    return responses.delivered(
        execution.authenticated(
            AutraWireRequest.callOf(request),
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.listKeys(accountId, context)));
  }

  @PostMapping(AutraPixBanking.PIX_KEYS_PATH)
  Object createKey(@PathVariable String accountId, HttpServletRequest request) {
    AutraApiCall call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.authenticated(
            call,
            AutraPixBanking::unauthenticated,
            (merchant, context) -> banking.createKey(call, accountId, context)));
  }
}
