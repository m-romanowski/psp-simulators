package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

interface PixReversals {
  Optional<PixReversal> underKey(TestRunId run, String owner, String account, String businessKey);

  Optional<PixReversal> byId(TestRunId run, String owner, String account, String id);

  Optional<PixReversal> at(TestRunId run, PixReversalAddress address);

  List<PixReversal> atAll(TestRunId run, List<PixReversalAddress> addresses);

  List<PixReversal> ofAccount(TestRunId run, String owner, String account);

  boolean insert(PixReversal reversal);

  int releaseLandedFailures(TestRunId run, String owner, String account, Instant now);

  void record(TestRunId run, PixReversalAddress address, PixReversalCompletedEvent event);

  Optional<PixReversalCompletedEvent> event(TestRunId run, PixReversalAddress address);

  List<ArrivalOf<PixReversal>> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit);

  Optional<Long> arrival(TestRunId run, PixReversalAddress address);

  int clear(TestRunId run);

  int clearAll();
}
