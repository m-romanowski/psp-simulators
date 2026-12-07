package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReversalAdmissionTest {
  private static final BigDecimal ORIGINAL = new BigDecimal("20.00");

  @Test
  void a_reversal_inside_the_window_the_remainder_and_the_balance_is_admitted() {
    assertThat(admitted("20", List.of(), "20", NOW)).isEmpty();
    assertThat(admitted("5", List.of(reversal("a", "15", NOW)), "5", NOW)).isEmpty();
  }

  @Test
  void the_window_is_checked_before_the_amount_and_the_balance() {
    assertThat(
            ReversalAdmission.refusalOf(
                PixReversalReason.REFUND,
                new BigDecimal("100"),
                NOW,
                ORIGINAL,
                List.of(),
                BigDecimal.ZERO,
                NOW.plus(Duration.ofDays(90))))
        .contains(ReversalRefusal.REFUND_WINDOW_EXPIRED);
  }

  @Test
  void reversals_that_still_hold_the_original_cap_what_remains() {
    var held = List.of(reversal("a", "15", NOW), reversal("b", "4.99", NOW));
    assertThat(admitted("0.01", held, "100", NOW)).isEmpty();
    assertThat(admitted("0.02", held, "100", NOW)).contains(ReversalRefusal.INVALID_AMOUNT);
    var released =
        List.of(
            reversal(
                "c",
                "20",
                PixReversalReason.REFUND,
                null,
                NOW,
                NOW,
                PixReversalStatus.FAILED,
                "AM04"));
    assertThat(admitted("20", released, "100", NOW)).isEmpty();
    var accepted =
        List.of(
            reversal(
                "d",
                "20",
                PixReversalReason.REFUND,
                null,
                NOW,
                NOW.plusSeconds(5),
                PixReversalStatus.FAILED,
                "AM04"));
    assertThat(admitted("1", accepted, "100", NOW)).contains(ReversalRefusal.INVALID_AMOUNT);
    assertThat(ReversalAdmission.heldAt(accepted, NOW)).isEqualByComparingTo("20");
    assertThat(ReversalAdmission.heldAt(accepted, NOW.plusSeconds(5))).isEqualByComparingTo("0");
  }

  @Test
  void a_released_failure_never_caps_the_remainder_even_when_the_clock_reads_it_accepted() {
    var released =
        List.of(
            ReversalFixtures.released(
                reversal(
                    "e",
                    "20",
                    PixReversalReason.REFUND,
                    null,
                    NOW,
                    NOW.plusSeconds(5),
                    PixReversalStatus.FAILED,
                    "AM04")));
    assertThat(admitted("20", released, "100", NOW)).isEmpty();
    assertThat(ReversalAdmission.heldAt(released, NOW)).isEqualByComparingTo("0");
  }

  @Test
  void the_balance_must_cover_the_whole_amount() {
    assertThat(admitted("10", List.of(), "10.00", NOW)).isEmpty();
    assertThat(admitted("10", List.of(), "9.99", NOW))
        .contains(ReversalRefusal.INSUFFICIENT_BALANCE);
  }

  private static Optional<ReversalRefusal> admitted(
      String amount, List<PixReversal> earlier, String balance, Instant now) {
    return ReversalAdmission.refusalOf(
        PixReversalReason.REFUND,
        new BigDecimal(amount),
        NOW,
        ORIGINAL,
        earlier,
        new BigDecimal(balance),
        now);
  }
}
