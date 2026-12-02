package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import java.util.Optional;

public interface PixCheckoutAccounts {
  Optional<AutraAcquiringAccount> find(TestRunId run, String accountId);
}
