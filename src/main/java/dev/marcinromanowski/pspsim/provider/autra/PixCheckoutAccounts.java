package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

interface PixCheckoutAccounts {
  Optional<AutraAcquiringAccount> find(TestRunId run, String accountId);
}
