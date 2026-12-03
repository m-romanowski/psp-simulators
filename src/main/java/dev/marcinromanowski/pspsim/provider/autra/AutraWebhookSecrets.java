package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

interface AutraWebhookSecrets {
  Optional<String> find(TestRunId run, String accountId);

  void save(TestRunId run, String accountId, String secret);

  int clear(TestRunId run);

  int clearAll();
}
