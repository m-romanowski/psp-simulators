package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import org.jspecify.annotations.Nullable;

public interface PixBankingSecrets {
  String reuseOrReplace(TestRunId run, String accountId, @Nullable String proposed);
}
