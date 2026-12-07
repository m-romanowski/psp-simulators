package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class PixReversalLandingTest {
  private static final Instant ACCEPTED = Instant.parse("2026-12-04T10:00:00.123456Z");

  @Test
  void by_default_a_reversal_lands_completed_at_its_acceptance() {
    var landing = PixReversalLanding.atAcceptance();
    assertThat(landing)
        .isEqualTo(new PixReversalLanding(Duration.ZERO, PixReversalStatus.COMPLETED, null));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void a_terminal_failure_lands_rejected_at_acceptance_with_its_code() {
    var landing = PixReversalLanding.rejectedWith("BACEN_UNAVAILABLE");
    assertThat(landing)
        .isEqualTo(
            new PixReversalLanding(Duration.ZERO, PixReversalStatus.REJECTED, "BACEN_UNAVAILABLE"));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void a_settling_outcome_lands_completed_without_a_code_and_failed_with_one_after_its_delay() {
    var completing = PixReversalLanding.settlingAfter(Duration.ofMillis(1500), null);
    assertThat(completing)
        .isEqualTo(
            new PixReversalLanding(Duration.ofMillis(1500), PixReversalStatus.COMPLETED, null));
    assertThat(completing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusMillis(1500));
    var failing = PixReversalLanding.settlingAfter(Duration.ofSeconds(2), "AM04");
    assertThat(failing)
        .isEqualTo(new PixReversalLanding(Duration.ofSeconds(2), PixReversalStatus.FAILED, "AM04"));
    assertThat(failing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusSeconds(2));
  }
}
