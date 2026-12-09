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
    actions.record(
        TheTrailRowASetupStepLeaves.of(
            module.id(), path, request, outcome, theStatusAPerformedStepIsAnsweredWith));
    return outcome;
  }

  public static AccountSetup theSetupAPerformedStepLeft(
      SimulatorProvider module, SetupStepRequest request) {
    return module
        .accountSetup(request.testRunId(), request.accountId())
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "provider "
                        + module.id().value()
                        + " performed step "
                        + request.step()
                        + " for account "
                        + request.accountId()
                        + " and then read no setup for that account, so there is no setup to"
                        + " answer"));
  }
}
