package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutSessions;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;

final class AutraPixCheckoutSessions implements PixCheckoutSessions {
  private final AutraSessions sessions;
  private final OpenAcquiringSession open;

  AutraPixCheckoutSessions(AutraSessions sessions, OpenAcquiringSession open) {
    this.sessions = sessions;
    this.open = open;
  }

  @Override
  public AutraOperationResult initialize(
      AutraApiCall call, AutraCallContext context, AutraAcquiringAccount account) {
    return open.handle(
        call, call.headers(), context.testRunId(), account, context.now(), AutraSessionKind.PIX);
  }

  @Override
  public boolean knowsTransactionalToken(TestRunId run, String token) {
    return TheSessionATransactionalTokenNames.find(sessions, run, token).isPresent();
  }

  @Override
  public String openForControl(AutraCallContext context, AutraAcquiringAccount account) {
    return open.aSessionClaimedFor(context.testRunId(), account, context.now())
        .transactionalToken();
  }
}
