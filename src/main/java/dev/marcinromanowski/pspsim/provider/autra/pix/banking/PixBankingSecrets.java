package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import org.jspecify.annotations.Nullable;

public interface PixBankingSecrets {
  enum Active {
    THE_CONFIGURED_WEBHOOK_SECRET,
    ONE_A_SUBSCRIPTION_SET,
    NONE
  }

  String reuseOrReplace(TestRunId run, String accountId, @Nullable String proposed);

  Active theActiveSecret(TestRunId run, String accountId);

  boolean keepTheActive(TestRunId run, String accountId);
}
