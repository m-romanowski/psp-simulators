package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

final class ReversalAdmission {
  private ReversalAdmission() {}

  static Optional<ReversalRejection> rejectionOf(
      BigDecimal amount,
      BigDecimal original,
      List<PixReversal> earlier,
      BigDecimal balance,
      Instant now) {
    if (heldAt(earlier, now).add(amount).compareTo(original) > 0) {
      return Optional.of(ReversalRejection.ABOVE_THE_REMAINING_VALUE);
    }
    if (balance.compareTo(amount) < 0) {
      return Optional.of(ReversalRejection.INSUFFICIENT_BALANCE);
    }
    return Optional.empty();
  }

  static BigDecimal heldAt(List<PixReversal> reversals, Instant now) {
    return reversals.stream()
        .filter(reversal -> reversal.holdsTheOriginalAt(now))
        .map(PixReversal::amount)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }
}
