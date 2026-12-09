package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Optional;

interface AutraMerchants {

  List<AutraMerchant> lock(TestRunId testRunId, List<String> accountIds);

  void lockRun(TestRunId run);

  void lockAll();

  void merge(TestRunId testRunId, List<AutraMerchant> configured);

  void remove(TestRunId testRunId, String accountId);

  Optional<AutraMerchant> find(TestRunId testRunId, String accountId);

  Optional<AutraMerchant> ofTheRunHolding(TestRunId testRunId, String documentId);

  Optional<AutraMerchant> ofTheBankingAccount(TestRunId testRunId, String accountUuid);

  Optional<AutraMerchant> ofTheTenant(TestRunId testRunId, String tenantId);

  List<AutraMerchant> byClientId(String clientId);
}
