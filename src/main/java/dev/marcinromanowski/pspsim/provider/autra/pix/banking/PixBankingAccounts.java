package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

public interface PixBankingAccounts {
  Optional<String> lockedAccountUuid(TestRunId run, String accountId);
}
