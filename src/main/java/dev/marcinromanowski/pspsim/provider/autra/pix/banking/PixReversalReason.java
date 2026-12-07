package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

enum PixReversalReason {
  REFUND("MD06"),
  WITHDRAW_ERROR("SL02"),
  MED_OPERATIONAL("BE08"),
  MED_FRAUD("FR01");

  private static final Duration REFUND_WINDOW = Duration.ofDays(90);
  private static final Duration MED_WINDOW = Duration.ofDays(80);

  private final String dockReasonCode;

  PixReversalReason(String dockReasonCode) {
    this.dockReasonCode = dockReasonCode;
  }

  static Optional<PixReversalReason> named(String value) {
    return Arrays.stream(values()).filter(reason -> reason.name().equals(value)).findFirst();
  }

  String dockReasonCode() {
    return dockReasonCode;
  }

  Optional<ReversalRefusal> refusalAt(Instant paidAt, Instant now) {
    return switch (this) {
      case WITHDRAW_ERROR -> Optional.empty();
      case REFUND -> closed(paidAt, now, REFUND_WINDOW, ReversalRefusal.REFUND_WINDOW_EXPIRED);
      case MED_OPERATIONAL, MED_FRAUD ->
          closed(paidAt, now, MED_WINDOW, ReversalRefusal.MED_WINDOW_EXPIRED);
    };
  }

  private static Optional<ReversalRefusal> closed(
      Instant paidAt, Instant now, Duration window, ReversalRefusal refusal) {
    return now.isBefore(paidAt.plus(window)) ? Optional.empty() : Optional.of(refusal);
  }
}
