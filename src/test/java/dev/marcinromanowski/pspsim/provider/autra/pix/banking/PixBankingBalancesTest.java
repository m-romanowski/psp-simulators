package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.RUN;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class PixBankingBalancesTest {
  private static final List<PixReversal> REVERSALS =
      List.of(
          reversal(
              "completed",
              "1",
              PixReversalReason.REFUND,
              null,
              NOW,
              NOW,
              PixReversalStatus.COMPLETED,
              null),
          reversal(
              "failed",
              "2.50",
              PixReversalReason.REFUND,
              null,
              NOW,
              NOW.plusSeconds(10),
              PixReversalStatus.FAILED,
              "AM04"),
          reversal(
              "rejected",
              "4",
              PixReversalReason.REFUND,
              null,
              NOW,
              NOW,
              PixReversalStatus.REJECTED,
              "AM04"));

  @Test
  void the_projected_balance_holds_back_reversals_bound_to_fail_until_they_land() {
    assertThat(PixBankingBalances.projected(new BigDecimal("7.50"), REVERSALS, NOW))
        .isEqualByComparingTo("5.00");
    assertThat(
            PixBankingBalances.projected(
                new BigDecimal("7.50"), REVERSALS, NOW.plusSeconds(10).minusNanos(1)))
        .isEqualByComparingTo("5.00");
    assertThat(PixBankingBalances.projected(new BigDecimal("7.50"), REVERSALS, NOW.plusSeconds(10)))
        .isEqualByComparingTo("7.50");
    assertThat(PixBankingBalances.projected(new BigDecimal("7.50"), List.of(), NOW))
        .isEqualByComparingTo("7.50");
  }

  @Test
  void the_projected_balance_holds_back_an_unconfirmed_failure_until_it_lands() {
    List<PixReversal> unconfirmed =
        List.of(
            ReversalFixtures.unconfirmedFailure("lost", "2.50", NOW, NOW.plusSeconds(10), "AM04"),
            ReversalFixtures.unconfirmed("pending", "1", NOW, NOW.plusSeconds(10)));
    assertThat(PixBankingBalances.projected(new BigDecimal("7.50"), unconfirmed, NOW))
        .isEqualByComparingTo("5.00");
    assertThat(
            PixBankingBalances.projected(
                new BigDecimal("7.50"), unconfirmed, NOW.plusSeconds(10).minusNanos(1)))
        .isEqualByComparingTo("5.00");
    assertThat(
            PixBankingBalances.projected(new BigDecimal("7.50"), unconfirmed, NOW.plusSeconds(10)))
        .isEqualByComparingTo("7.50");
  }

  @Test
  void a_released_failure_is_never_held_back_whatever_the_clock_reads() {
    PixReversal released =
        ReversalFixtures.released(
            reversal(
                "released",
                "2.50",
                PixReversalReason.REFUND,
                null,
                NOW,
                NOW.plusSeconds(10),
                PixReversalStatus.FAILED,
                "AM04"));
    assertThat(PixBankingBalances.projected(new BigDecimal("7.50"), List.of(released), NOW))
        .isEqualByComparingTo("7.50");
    assertThat(
            PixBankingBalances.projected(
                new BigDecimal("7.50"), List.of(released), NOW.minusSeconds(60)))
        .isEqualByComparingTo("7.50");
  }

  @Test
  void the_account_balance_projects_the_stored_balance_over_the_accounts_own_reversals() {
    PixReceipts receipts = mock(PixReceipts.class);
    PixReversals reversals = mock(PixReversals.class);
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("7.50"));
    when(reversals.ofAccount(RUN, "owner", "bank")).thenReturn(REVERSALS);
    when(receipts.balance(RUN, "owner", "other")).thenReturn(BigDecimal.ONE);
    var balances = new PixBankingBalances(receipts, reversals);
    assertThat(balances.at(RUN, "owner", "bank", NOW)).isEqualByComparingTo("5.00");
    assertThat(balances.at(RUN, "owner", "other", NOW)).isEqualByComparingTo("1");
  }
}
