package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import java.util.Arrays;
import java.util.Optional;

enum PixReversalStatus {
  SENDING(NormalizedStatus.PROCESSING, true),
  ACCEPTED(NormalizedStatus.PROCESSING, true),
  COMPLETED(NormalizedStatus.SUCCEEDED, true),
  FAILED(NormalizedStatus.FAILED, false),
  REJECTED(NormalizedStatus.FAILED, false);

  private final NormalizedStatus normalized;
  private final boolean holdsTheOriginal;

  PixReversalStatus(NormalizedStatus normalized, boolean holdsTheOriginal) {
    this.normalized = normalized;
    this.holdsTheOriginal = holdsTheOriginal;
  }

  static Optional<PixReversalStatus> named(String value) {
    return Arrays.stream(values()).filter(status -> status.name().equals(value)).findFirst();
  }

  NormalizedStatus normalized() {
    return normalized;
  }

  boolean holdsTheOriginal() {
    return holdsTheOriginal;
  }

  boolean failed() {
    return normalized == NormalizedStatus.FAILED;
  }
}
