package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

public interface PixBankingAccounts {
  record Account(String accountUuid, String tenantId) {}

  Optional<Account> lock(TestRunId run, String accountId);
}
