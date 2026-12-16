package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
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
  void the_remainder_is_checked_before_the_balance() {
    assertThat(admitted("21", List.of(), "0", NOW))
        .contains(ReversalRejection.ABOVE_THE_REMAINING_VALUE);
  }

  @Test
  void reversals_that_still_hold_the_original_cap_what_remains() {
    var held = List.of(reversal("a", "15", NOW), reversal("b", "4.99", NOW));
    assertThat(admitted("0.01", held, "100", NOW)).isEmpty();
    assertThat(admitted("0.02", held, "100", NOW))
        .contains(ReversalRejection.ABOVE_THE_REMAINING_VALUE);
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
    assertThat(admitted("1", accepted, "100", NOW))
        .contains(ReversalRejection.ABOVE_THE_REMAINING_VALUE);
    assertThat(ReversalAdmission.heldAt(accepted, NOW)).isEqualByComparingTo("20");
    assertThat(ReversalAdmission.heldAt(accepted, NOW.plusSeconds(5))).isEqualByComparingTo("0");
  }

  @Test
  void an_unconfirmed_failure_caps_what_remains_until_it_lands() {
    var unconfirmed =
        List.of(ReversalFixtures.unconfirmedFailure("u", "20", NOW, NOW.plusSeconds(5), "AM04"));
    assertThat(admitted("1", unconfirmed, "100", NOW))
        .contains(ReversalRejection.ABOVE_THE_REMAINING_VALUE);
    assertThat(ReversalAdmission.heldAt(unconfirmed, NOW)).isEqualByComparingTo("20");
    assertThat(ReversalAdmission.heldAt(unconfirmed, NOW.plusSeconds(5).minusNanos(1)))
        .isEqualByComparingTo("20");
    assertThat(ReversalAdmission.heldAt(unconfirmed, NOW.plusSeconds(5))).isEqualByComparingTo("0");
    assertThat(admitted("20", unconfirmed, "100", NOW.plusSeconds(5))).isEmpty();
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
        .contains(ReversalRejection.INSUFFICIENT_BALANCE);
  }

  @Test
  void a_rejection_names_its_rule_in_the_reason_it_answers_and_stores() {
    assertThat(ReversalRejection.STATUS).isEqualTo(422);
    assertThat(ReversalRejection.CODE).isEqualTo("REVERSAL_REJECTED");
    assertThat(ReversalRejection.ABOVE_THE_REMAINING_VALUE.reason())
        .isEqualTo("The reversals of the original Pix would exceed its amount.");
    assertThat(ReversalRejection.INSUFFICIENT_BALANCE.reason())
        .isEqualTo("The account balance does not cover the reversal amount.");
  }

  private static Optional<ReversalRejection> admitted(
      String amount, List<PixReversal> earlier, String balance, Instant now) {
    return ReversalAdmission.rejectionOf(
        new BigDecimal(amount), ORIGINAL, earlier, new BigDecimal(balance), now);
  }
}
