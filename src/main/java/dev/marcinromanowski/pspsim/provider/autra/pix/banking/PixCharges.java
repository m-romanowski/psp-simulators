package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

interface PixCharges {
  Optional<PixCharge> underKey(TestRunId run, String owner, String account, String txId);

  Optional<PixCharge> byVendorId(TestRunId run, String owner, String account, String id);

  Optional<PixCharge> at(TestRunId run, PixChargeAddress address);

  Optional<PixCharge> paidWith(TestRunId run, String owner, String account, String endToEnd);

  boolean insert(PixCharge charge);

  List<ArrivalOf<PixCharge>> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit);

  List<PixCharge> atAll(TestRunId run, List<PixChargeAddress> addresses);

  Optional<Long> arrival(TestRunId run, PixChargeAddress address);

  boolean hasCharges(TestRunId run, String owner);

  List<PixCharge> paidTo(TestRunId run, String owner);

  int clear(TestRunId run);

  int clearAll();
}
