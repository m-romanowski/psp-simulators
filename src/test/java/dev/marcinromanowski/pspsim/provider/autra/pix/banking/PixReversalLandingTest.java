package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class PixReversalLandingTest {
  private static final Instant ACCEPTED = Instant.parse("2026-12-04T10:00:00.123456Z");

  @Test
  void by_default_a_reversal_lands_completed_at_its_acceptance() {
    var landing = PixReversalLanding.atAcceptance();
    assertThat(landing)
        .isEqualTo(new PixReversalLanding(Duration.ZERO, PixReversalStatus.COMPLETED, null, false));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void a_reversal_completed_in_the_response_lands_completed_at_acceptance_and_is_answered_so() {
    var landing = PixReversalLanding.completedInTheResponse();
    assertThat(landing)
        .isEqualTo(new PixReversalLanding(Duration.ZERO, PixReversalStatus.COMPLETED, null, true));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void only_a_completion_at_acceptance_can_be_answered_completed() {
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ofMillis(1), PixReversalStatus.COMPLETED, null, true))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "A Pix Banking reversal answered COMPLETED by its POST lands COMPLETED at acceptance.");
    assertThatThrownBy(
            () -> new PixReversalLanding(Duration.ZERO, PixReversalStatus.REJECTED, "AM04", true))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            new PixReversalLanding(Duration.ofMillis(1), PixReversalStatus.FAILED, "AM04", false))
        .extracting(PixReversalLanding::answeredCompleted)
        .isEqualTo(false);
  }

  @Test
  void a_terminal_failure_lands_rejected_at_acceptance_with_its_code() {
    var landing = PixReversalLanding.rejectedWith("BACEN_UNAVAILABLE");
    assertThat(landing)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ZERO, PixReversalStatus.REJECTED, "BACEN_UNAVAILABLE", false));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void a_settling_outcome_lands_completed_without_a_code_and_failed_with_one_after_its_delay() {
    var completing = PixReversalLanding.settlingAfter(Duration.ofMillis(1500), null);
    assertThat(completing)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ofMillis(1500), PixReversalStatus.COMPLETED, null, false));
    assertThat(completing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusMillis(1500));
    var failing = PixReversalLanding.settlingAfter(Duration.ofSeconds(2), "AM04");
    assertThat(failing)
        .isEqualTo(
            new PixReversalLanding(Duration.ofSeconds(2), PixReversalStatus.FAILED, "AM04", false));
    assertThat(failing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusSeconds(2));
  }
}
