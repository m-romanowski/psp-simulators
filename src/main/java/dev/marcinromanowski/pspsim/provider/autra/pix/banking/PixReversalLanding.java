package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

record PixReversalLanding(
    Duration after,
    PixReversalStatus landsAs,
    @Nullable String lastError,
    boolean answeredCompleted) {

  PixReversalLanding {
    if (answeredCompleted && (!after.isZero() || landsAs != PixReversalStatus.COMPLETED)) {
      throw new IllegalArgumentException(
          "A Pix Banking reversal answered COMPLETED by its POST lands COMPLETED at acceptance.");
    }
  }

  static PixReversalLanding atAcceptance() {
    return new PixReversalLanding(Duration.ZERO, PixReversalStatus.COMPLETED, null, false);
  }

  static PixReversalLanding completedInTheResponse() {
    return new PixReversalLanding(Duration.ZERO, PixReversalStatus.COMPLETED, null, true);
  }

  static PixReversalLanding rejectedWith(String providerCode) {
    return new PixReversalLanding(Duration.ZERO, PixReversalStatus.REJECTED, providerCode, false);
  }

  static PixReversalLanding settlingAfter(Duration settlesAfter, @Nullable String providerCode) {
    return providerCode == null
        ? new PixReversalLanding(settlesAfter, PixReversalStatus.COMPLETED, null, false)
        : new PixReversalLanding(settlesAfter, PixReversalStatus.FAILED, providerCode, false);
  }

  Instant landsAt(Instant acceptedAt) {
    return acceptedAt.plus(after);
  }
}
