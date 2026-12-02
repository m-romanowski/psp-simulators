package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;

public interface PixCheckoutSessions {
  AutraOperationResult initialize(
      AutraApiCall call, AutraCallContext context, AutraAcquiringAccount account);

  boolean knowsTransactionalToken(TestRunId run, String token);

  String openForControl(AutraCallContext context, AutraAcquiringAccount account);
}
