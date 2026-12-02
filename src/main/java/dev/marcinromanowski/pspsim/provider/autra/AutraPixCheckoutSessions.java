package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;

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
    return sessions.session(run, token).isPresent();
  }

  @Override
  public String openForControl(AutraCallContext context, AutraAcquiringAccount account) {
    return open.aSessionClaimedFor(context.testRunId(), account, context.now())
        .transactionalToken();
  }
}
