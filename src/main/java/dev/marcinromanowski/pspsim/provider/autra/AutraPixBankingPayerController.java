package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AutraPixBankingPayerController {
  private final AutraPixBanking banking;
  private final SimulatorClock clock;

  AutraPixBankingPayerController(AutraPixBanking banking, SimulatorClock clock) {
    this.banking = banking;
    this.clock = clock;
  }

  @GetMapping(value = AutraPixBanking.PAYER_PATH, produces = "text/html; charset=utf-8")
  ResponseEntity<byte[]> open(@RequestParam String testRunId, @RequestParam String charge) {
    TestRunId run = TestRunId.of(testRunId);
    Optional<String> page = banking.payerPage(run, charge, clock.now(run));
    return ResponseEntity.status(page.isPresent() ? 200 : 404)
        .header("Content-Type", "text/html; charset=utf-8")
        .headers(headers -> AutraPixBanking.payerHeaders().forEach(headers::add))
        .body(page.orElseGet(banking::missingPayerPage).getBytes(StandardCharsets.UTF_8));
  }
}
