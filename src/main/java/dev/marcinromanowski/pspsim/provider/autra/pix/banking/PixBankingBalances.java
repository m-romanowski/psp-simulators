package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

final class PixBankingBalances {
  private final PixReceipts receipts;
  private final PixReversals reversals;

  PixBankingBalances(PixReceipts receipts, PixReversals reversals) {
    this.receipts = receipts;
    this.reversals = reversals;
  }

  BigDecimal at(TestRunId run, String owner, String account, Instant now) {
    return projected(
        receipts.balance(run, owner, account), reversals.ofAccount(run, owner, account), now);
  }

  static BigDecimal projected(BigDecimal stored, List<PixReversal> reversals, Instant now) {
    return reversals.stream()
        .filter(reversal -> reversal.heldFromTheBalanceAt(now))
        .map(PixReversal::amount)
        .reduce(stored, BigDecimal::subtract);
  }
}
