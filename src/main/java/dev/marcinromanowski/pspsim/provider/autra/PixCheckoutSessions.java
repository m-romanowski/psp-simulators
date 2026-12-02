package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;

interface PixCheckoutSessions {
  AutraOperationResult initialize(
      AutraApiCall call, AutraCallContext context, AutraAcquiringAccount account);

  boolean knowsTransactionalToken(TestRunId run, String token);

  String openForControl(AutraCallContext context, AutraAcquiringAccount account);
}
