package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.math.BigDecimal;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

final class ReversalFixtures {
  static final TestRunId RUN = TestRunId.of("reversal-unit");
  static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  static final PixChargeAddress CHARGE = new PixChargeAddress("owner", "bank", "charge");

  private ReversalFixtures() {}

  static PixReversal reversal(String id, String amount, Instant createdAt) {
    return reversal(
        id,
        amount,
        PixReversalReason.REFUND,
        null,
        createdAt,
        createdAt,
        PixReversalStatus.COMPLETED,
        null);
  }

  static PixReversal released(PixReversal landed) {
    return new PixReversal(
        landed.run(),
        landed.address(),
        landed.original(),
        landed.originalBusinessKey(),
        landed.originalEndToEnd(),
        landed.businessKey(),
        landed.endToEnd(),
        landed.amount(),
        landed.reason(),
        landed.description(),
        landed.createdAt(),
        landed.landsAt(),
        landed.landsAs(),
        landed.readsBeforeLanding(),
        landed.lastError(),
        landed.answeredCompleted(),
        true,
        landed.origin());
  }

  static PixReversal reversal(
      String id,
      String amount,
      PixReversalReason reason,
      @Nullable String description,
      Instant createdAt,
      Instant landsAt,
      PixReversalStatus landsAs,
      @Nullable String lastError) {
    return new PixReversal(
        RUN,
        new PixReversalAddress("owner", "bank", id),
        CHARGE,
        "TXID",
        "E2E",
        "key-" + id,
        "E00000000202612041000REV" + id.toUpperCase(java.util.Locale.ROOT),
        new BigDecimal(amount),
        reason,
        description,
        createdAt,
        landsAt,
        landsAs,
        PixReversalStatus.ACCEPTED,
        lastError,
        false,
        false,
        ObjectOrigin.PROVIDER_API);
  }

  static PixReversal unconfirmed(String id, String amount, Instant createdAt, Instant landsAt) {
    return new PixReversal(
        RUN,
        new PixReversalAddress("owner", "bank", id),
        CHARGE,
        "TXID",
        "E2E",
        "key-" + id,
        "E00000000202612041000REV" + id.toUpperCase(java.util.Locale.ROOT),
        new BigDecimal(amount),
        PixReversalReason.REFUND,
        null,
        createdAt,
        landsAt,
        PixReversalStatus.COMPLETED,
        PixReversalStatus.FAILED,
        null,
        false,
        false,
        ObjectOrigin.PROVIDER_API);
  }

  static PixReversal unconfirmedFailure(
      String id, String amount, Instant createdAt, Instant landsAt, String lastError) {
    return new PixReversal(
        RUN,
        new PixReversalAddress("owner", "bank", id),
        CHARGE,
        "TXID",
        "E2E",
        "key-" + id,
        "E00000000202612041000REV" + id.toUpperCase(java.util.Locale.ROOT),
        new BigDecimal(amount),
        PixReversalReason.REFUND,
        null,
        createdAt,
        landsAt,
        PixReversalStatus.FAILED,
        PixReversalStatus.FAILED,
        lastError,
        false,
        false,
        ObjectOrigin.PROVIDER_API);
  }

  static PixReversal answeredCompleted(String id, String amount, Instant createdAt) {
    return new PixReversal(
        RUN,
        new PixReversalAddress("owner", "bank", id),
        CHARGE,
        "TXID",
        "E2E",
        "key-" + id,
        "E00000000202612041000REV" + id.toUpperCase(java.util.Locale.ROOT),
        new BigDecimal(amount),
        PixReversalReason.REFUND,
        null,
        createdAt,
        createdAt,
        PixReversalStatus.COMPLETED,
        PixReversalStatus.ACCEPTED,
        null,
        true,
        false,
        ObjectOrigin.PROVIDER_API);
  }
}
