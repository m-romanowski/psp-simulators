package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.audit.ActionTrail;

public final class SetupStepControl {

  private SetupStepControl() {}

  public static SetupStepOutcome perform(
      SimulatorProvider module,
      SetupStepRequest request,
      ActionTrail actions,
      String path,
      int theStatusAPerformedStepIsAnsweredWith) {
    SetupStepOutcome outcome = module.performSetupStep(request);
    if (outcome instanceof SetupStepOutcome.Performed performed
        && !performed.setup().accountId().equals(request.accountId())) {
      throw new IllegalStateException(
          "provider "
              + module.id().value()
              + " performed a step for account "
              + request.accountId()
              + " and answered the setup of "
              + performed.setup().accountId()
              + ", and a caller shown that setup would read another account's steps as its own");
    }
    actions.record(
        TheTrailRowASetupStepLeaves.of(
            module.id(), path, request, outcome, theStatusAPerformedStepIsAnsweredWith));
    return outcome;
  }
}
