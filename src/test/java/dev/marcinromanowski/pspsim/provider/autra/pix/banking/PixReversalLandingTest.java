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
        .isEqualTo(
            new PixReversalLanding(
                Duration.ZERO,
                PixReversalStatus.COMPLETED,
                PixReversalStatus.ACCEPTED,
                null,
                false));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void a_reversal_completed_in_the_response_lands_completed_at_acceptance_and_is_answered_so() {
    var landing = PixReversalLanding.completedInTheResponse();
    assertThat(landing)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ZERO,
                PixReversalStatus.COMPLETED,
                PixReversalStatus.ACCEPTED,
                null,
                true));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void only_a_completion_at_acceptance_can_be_answered_completed() {
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ofMillis(1),
                    PixReversalStatus.COMPLETED,
                    PixReversalStatus.ACCEPTED,
                    null,
                    true))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "A Pix Banking reversal answered COMPLETED by its POST lands COMPLETED at acceptance.");
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ZERO,
                    PixReversalStatus.REJECTED,
                    PixReversalStatus.ACCEPTED,
                    "AM04",
                    true))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            new PixReversalLanding(
                Duration.ofMillis(1),
                PixReversalStatus.FAILED,
                PixReversalStatus.ACCEPTED,
                "AM04",
                false))
        .extracting(PixReversalLanding::answeredCompleted)
        .isEqualTo(false);
  }

  @Test
  void a_terminal_failure_lands_rejected_at_acceptance_with_its_code() {
    var landing = PixReversalLanding.rejectedWith("BACEN_UNAVAILABLE");
    assertThat(landing)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ZERO,
                PixReversalStatus.REJECTED,
                PixReversalStatus.ACCEPTED,
                "BACEN_UNAVAILABLE",
                false));
    assertThat(landing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED);
  }

  @Test
  void a_settling_outcome_lands_completed_without_a_code_and_failed_with_one_after_its_delay() {
    var completing = PixReversalLanding.settlingAfter(Duration.ofMillis(1500), null);
    assertThat(completing)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ofMillis(1500),
                PixReversalStatus.COMPLETED,
                PixReversalStatus.ACCEPTED,
                null,
                false));
    assertThat(completing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusMillis(1500));
    var failing = PixReversalLanding.settlingAfter(Duration.ofSeconds(2), "AM04");
    assertThat(failing)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ofSeconds(2),
                PixReversalStatus.FAILED,
                PixReversalStatus.ACCEPTED,
                "AM04",
                false));
    assertThat(failing.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusSeconds(2));
  }

  @Test
  void an_unconfirmed_answer_reads_failed_until_it_lands_completed_after_its_delay() {
    var unconfirmed = PixReversalLanding.unconfirmedUntil(Duration.ofSeconds(30), null);
    assertThat(unconfirmed)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ofSeconds(30),
                PixReversalStatus.COMPLETED,
                PixReversalStatus.FAILED,
                null,
                false));
    assertThat(unconfirmed.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusSeconds(30));
  }

  @Test
  void an_unconfirmed_answer_naming_a_code_reads_failed_and_lands_failed_with_it_after_its_delay() {
    var unconfirmed = PixReversalLanding.unconfirmedUntil(Duration.ofSeconds(45), "AM04");
    assertThat(unconfirmed)
        .isEqualTo(
            new PixReversalLanding(
                Duration.ofSeconds(45),
                PixReversalStatus.FAILED,
                PixReversalStatus.FAILED,
                "AM04",
                false));
    assertThat(unconfirmed.landsAt(ACCEPTED)).isEqualTo(ACCEPTED.plusSeconds(45));
  }

  @Test
  void a_reversal_reads_only_accepted_or_failed_before_it_lands() {
    for (PixReversalStatus refused :
        new PixReversalStatus[] {
          PixReversalStatus.SENDING, PixReversalStatus.COMPLETED, PixReversalStatus.REJECTED
        }) {
      assertThatThrownBy(
              () ->
                  new PixReversalLanding(
                      Duration.ofSeconds(1), PixReversalStatus.COMPLETED, refused, null, false))
          .as(refused.name())
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage(
              "A Pix Banking reversal reads ACCEPTED or FAILED before it lands, never "
                  + refused.name()
                  + ".");
    }
  }

  @Test
  void only_a_completion_or_a_failure_after_a_delay_reads_failed_before_it_lands() {
    String refusal =
        "A Pix Banking reversal reads FAILED before it lands only while its unconfirmed answer"
            + " waits to land COMPLETED or FAILED later.";
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ofSeconds(1),
                    PixReversalStatus.REJECTED,
                    PixReversalStatus.FAILED,
                    "AM04",
                    false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(refusal);
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ofSeconds(1),
                    PixReversalStatus.SENDING,
                    PixReversalStatus.FAILED,
                    null,
                    false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(refusal);
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ZERO,
                    PixReversalStatus.COMPLETED,
                    PixReversalStatus.FAILED,
                    null,
                    false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(refusal);
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ZERO,
                    PixReversalStatus.FAILED,
                    PixReversalStatus.FAILED,
                    "AM04",
                    false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(refusal);
    assertThatThrownBy(
            () ->
                new PixReversalLanding(
                    Duration.ofSeconds(-1),
                    PixReversalStatus.COMPLETED,
                    PixReversalStatus.FAILED,
                    null,
                    false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(refusal);
    assertThat(
            new PixReversalLanding(
                    Duration.ofNanos(1),
                    PixReversalStatus.COMPLETED,
                    PixReversalStatus.FAILED,
                    null,
                    false)
                .readsBeforeLanding())
        .isEqualTo(PixReversalStatus.FAILED);
    assertThat(
            new PixReversalLanding(
                    Duration.ofNanos(1),
                    PixReversalStatus.FAILED,
                    PixReversalStatus.FAILED,
                    "AM04",
                    false)
                .readsBeforeLanding())
        .isEqualTo(PixReversalStatus.FAILED);
  }
}
