package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

record PixReversalLanding(
    Duration after,
    PixReversalStatus landsAs,
    PixReversalStatus readsBeforeLanding,
    @Nullable String lastError,
    boolean answeredCompleted) {

  PixReversalLanding {
    if (answeredCompleted && (!after.isZero() || landsAs != PixReversalStatus.COMPLETED)) {
      throw new IllegalArgumentException(
          "A Pix Banking reversal answered COMPLETED by its POST lands COMPLETED at acceptance.");
    }
    if (readsBeforeLanding != PixReversalStatus.ACCEPTED
        && readsBeforeLanding != PixReversalStatus.FAILED) {
      throw new IllegalArgumentException(
          "A Pix Banking reversal reads ACCEPTED or FAILED before it lands, never "
              + readsBeforeLanding
              + ".");
    }
    if (readsBeforeLanding == PixReversalStatus.FAILED
        && ((landsAs != PixReversalStatus.COMPLETED && landsAs != PixReversalStatus.FAILED)
            || !after.isPositive())) {
      throw new IllegalArgumentException(
          "A Pix Banking reversal reads FAILED before it lands only while its unconfirmed answer"
              + " waits to land COMPLETED or FAILED later.");
    }
  }

  static PixReversalLanding atAcceptance() {
    return new PixReversalLanding(
        Duration.ZERO, PixReversalStatus.COMPLETED, PixReversalStatus.ACCEPTED, null, false);
  }

  static PixReversalLanding completedInTheResponse() {
    return new PixReversalLanding(
        Duration.ZERO, PixReversalStatus.COMPLETED, PixReversalStatus.ACCEPTED, null, true);
  }

  static PixReversalLanding rejectedWith(String providerCode) {
    return new PixReversalLanding(
        Duration.ZERO, PixReversalStatus.REJECTED, PixReversalStatus.ACCEPTED, providerCode, false);
  }

  static PixReversalLanding settlingAfter(Duration settlesAfter, @Nullable String providerCode) {
    return providerCode == null
        ? new PixReversalLanding(
            settlesAfter, PixReversalStatus.COMPLETED, PixReversalStatus.ACCEPTED, null, false)
        : new PixReversalLanding(
            settlesAfter,
            PixReversalStatus.FAILED,
            PixReversalStatus.ACCEPTED,
            providerCode,
            false);
  }

  static PixReversalLanding unconfirmedUntil(Duration settlesAfter, @Nullable String providerCode) {
    return providerCode == null
        ? new PixReversalLanding(
            settlesAfter, PixReversalStatus.COMPLETED, PixReversalStatus.FAILED, null, false)
        : new PixReversalLanding(
            settlesAfter, PixReversalStatus.FAILED, PixReversalStatus.FAILED, providerCode, false);
  }

  Instant landsAt(Instant acceptedAt) {
    return acceptedAt.plus(after);
  }
}
