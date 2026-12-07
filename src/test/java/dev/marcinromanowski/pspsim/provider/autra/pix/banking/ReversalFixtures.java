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
        new BigDecimal(amount),
        reason,
        description,
        createdAt,
        landsAt,
        landsAs,
        lastError,
        "fp",
        "{\"stored\":true}",
        ObjectOrigin.PROVIDER_API);
  }
}
