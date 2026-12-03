package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

interface PixSubscriptions {
  Optional<PixSubscription> find(TestRunId run, String accountId);

  void save(TestRunId run, String accountId, PixSubscription subscription);

  int clear(TestRunId run);

  int clearAll();
}
