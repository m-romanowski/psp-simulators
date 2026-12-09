package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;

interface PixKeys {
  List<PixKey> of(TestRunId run, String accountId);

  boolean insertIfAbsent(TestRunId run, String accountId, PixKey key);

  boolean hasKeys(TestRunId run, String accountId);

  int clear(TestRunId run);

  int clearAll();
}
