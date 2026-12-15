package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

record PixReversalLanding(Duration after, PixReversalStatus landsAs, @Nullable String lastError) {

  PixReversalLanding {
    if (landsAs == PixReversalStatus.FAILED && !after.isPositive()) {
      throw new IllegalArgumentException(
          "A Pix Banking reversal fails in processing only after a positive delay, because one"
              + " that lands FAILED at its creation is a reversal rejected at submission.");
    }
  }

  static PixReversalLanding atAcceptance() {
    return new PixReversalLanding(Duration.ZERO, PixReversalStatus.COMPLETED, null);
  }

  static PixReversalLanding rejectedWith(String providerCode) {
    return new PixReversalLanding(Duration.ZERO, PixReversalStatus.REJECTED, providerCode);
  }

  static PixReversalLanding settlingAfter(Duration settlesAfter, @Nullable String providerCode) {
    return providerCode == null
        ? new PixReversalLanding(settlesAfter, PixReversalStatus.COMPLETED, null)
        : new PixReversalLanding(settlesAfter, PixReversalStatus.FAILED, providerCode);
  }

  Instant landsAt(Instant acceptedAt) {
    return acceptedAt.plus(after);
  }
}
