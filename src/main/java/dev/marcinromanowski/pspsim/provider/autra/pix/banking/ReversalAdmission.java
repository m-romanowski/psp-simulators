package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

final class ReversalAdmission {
  private ReversalAdmission() {}

  static Optional<ReversalRefusal> refusalOf(
      PixReversalReason reason,
      BigDecimal amount,
      Instant paidAt,
      BigDecimal original,
      List<PixReversal> earlier,
      BigDecimal balance,
      Instant now) {
    Optional<ReversalRefusal> window = reason.refusalAt(paidAt, now);
    if (window.isPresent()) {
      return window;
    }
    if (heldAt(earlier, now).add(amount).compareTo(original) > 0) {
      return Optional.of(ReversalRefusal.INVALID_AMOUNT);
    }
    if (balance.compareTo(amount) < 0) {
      return Optional.of(ReversalRefusal.INSUFFICIENT_BALANCE);
    }
    return Optional.empty();
  }

  static BigDecimal heldAt(List<PixReversal> reversals, Instant now) {
    return reversals.stream()
        .filter(reversal -> reversal.statusAt(now).holdsTheOriginal())
        .map(PixReversal::amount)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }
}
