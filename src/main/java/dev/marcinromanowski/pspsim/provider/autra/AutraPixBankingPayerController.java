package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.fault.RenderedResponse;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AutraPixBankingPayerController {
  private final AutraPixBanking banking;
  private final SimulatorClock clock;
  private final AutraApiExecution execution;
  private final AutraHttpResponses responses;

  AutraPixBankingPayerController(
      AutraPixBanking banking,
      SimulatorClock clock,
      AutraApiExecution execution,
      AutraHttpResponses responses) {
    this.banking = banking;
    this.clock = clock;
    this.execution = execution;
    this.responses = responses;
  }

  @PostMapping(value = AutraPixBanking.PAYER_PATH, produces = "text/html; charset=utf-8")
  Object pay(
      @RequestParam(TestRunId.THE_PARAMETER_A_REQUEST_NAMES_IT_IN) String testRunId,
      @RequestParam String charge,
      HttpServletRequest request,
      HttpServletResponse outbound) {
    TestRunId run = TestRunId.theRunARowAboutThisRequestBelongsTo(testRunId, TestRunId.UNKNOWN);
    AutraPixBanking.payerHeaders().forEach(outbound::setHeader);
    var call = AutraWireRequest.callOf(request);
    return responses.delivered(
        execution.payer(
            call,
            banking.whereItsPayerIsRecorded(testRunId, charge),
            banking.ownerOf(charge),
            () -> banking.pay(call, run, charge, clock.now(run)),
            result -> pageAfterPayment(run, charge, result)));
  }

  private RenderedResponse pageAfterPayment(
      TestRunId run, String charge, AutraOperationResult result) {
    if (result.outcome() != ProviderOutcome.SUCCESS) {
      return AutraApiExecution.renderedBody(result.body());
    }
    String html =
        banking.payerPage(run, charge, clock.now(run)).orElseGet(banking::missingPayerPage);
    return new RenderedResponse(
        200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
  }

  @GetMapping(value = AutraPixBanking.PAYER_PATH, produces = "text/html; charset=utf-8")
  ResponseEntity<byte[]> open(@RequestParam String testRunId, @RequestParam String charge) {
    TestRunId run = TestRunId.theRunARowAboutThisRequestBelongsTo(testRunId, TestRunId.UNKNOWN);
    Optional<String> page = banking.payerPage(run, charge, clock.now(run));
    return ResponseEntity.status(page.isPresent() ? 200 : 404)
        .header("Content-Type", "text/html; charset=utf-8")
        .headers(headers -> AutraPixBanking.payerHeaders().forEach(headers::add))
        .body(page.orElseGet(banking::missingPayerPage).getBytes(StandardCharsets.UTF_8));
  }
}
