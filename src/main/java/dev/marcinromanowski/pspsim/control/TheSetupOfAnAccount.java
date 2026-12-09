package dev.marcinromanowski.pspsim.control;

import dev.marcinromanowski.pspsim.control.ControlPayloads.ControlError;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.audit.ActionTrail;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepControl;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepRequest;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.spi.TheTrailRowASetupStepLeaves;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
final class TheSetupOfAnAccount {

  static final String THE_ROUTE_A_SETUP_IS_READ_ON = "/accounts/{accountId}/setup";

  static final String THE_ROUTE_A_STEP_IS_PERFORMED_ON = THE_ROUTE_A_SETUP_IS_READ_ON + "/{step}";

  static final String THIS_RUN_HOLDS_NO_SETUP_FOR_THAT_ACCOUNT =
      "This run holds no one-time setup for that account: the provider declares none, or the run"
          + " configures no such account.";

  private final ProviderRegistry providers;
  private final ActionTrail actions;
  private final TestRunId defaultTestRun;

  TheSetupOfAnAccount(
      ProviderRegistry providers,
      ActionTrail actions,
      @Value("${simulator.default-test-run-id}") String defaultTestRunId) {
    this.providers = providers;
    this.actions = actions;
    this.defaultTestRun = TestRunId.of(defaultTestRunId);
  }

  record Answer(int status, Object body) {}

  Answer of(String provider, @Nullable String testRunId, String accountId) {
    SimulatorProvider module = providers.find(provider).orElse(null);
    if (module == null) {
      return theRefusalOfAnUnknownProvider();
    }
    TestRunId run;
    try {
      run = TestRunId.declaredOr(testRunId, defaultTestRun);
    } catch (IllegalArgumentException rejected) {
      return new Answer(
          HttpStatus.BAD_REQUEST.value(), new ControlError(String.valueOf(rejected.getMessage())));
    }
    return module
        .accountSetup(run, accountId)
        .map(setup -> new Answer(HttpStatus.OK.value(), setup))
        .orElseGet(
            () ->
                new Answer(
                    HttpStatus.NOT_FOUND.value(),
                    new ControlError(THIS_RUN_HOLDS_NO_SETUP_FOR_THAT_ACCOUNT)));
  }

  Answer performed(
      String provider,
      @Nullable String testRunId,
      String accountId,
      String step,
      @Nullable Map<String, String> fields) {
    SimulatorProvider module = providers.find(provider).orElse(null);
    if (module == null) {
      return theRefusalOfAnUnknownProvider();
    }
    String path = theRouteAStepIsPerformedOn(provider, accountId, step);
    SetupStepRequest request;
    try {
      request =
          SetupStepRequest.of(
              TestRunId.declaredOr(testRunId, defaultTestRun),
              accountId,
              step,
              fields,
              ObjectOrigin.CONTROL_API);
    } catch (IllegalArgumentException unreadable) {
      String refusal = String.valueOf(unreadable.getMessage());
      actions.record(
          TheTrailRowASetupStepLeaves.ofARequestTurnedAwayBeforeTheProviderWasReached(
              module.id(),
              TestRunId.theRunARowAboutThisRequestBelongsTo(testRunId, defaultTestRun),
              ObjectOrigin.CONTROL_API,
              path,
              accountId,
              step,
              refusal));
      return new Answer(HttpStatus.BAD_REQUEST.value(), new ControlError(refusal));
    }
    SetupStepOutcome outcome =
        SetupStepControl.perform(module, request, actions, path, HttpStatus.OK.value());
    if (outcome instanceof SetupStepOutcome.Performed) {
      return new Answer(
          HttpStatus.OK.value(), SetupStepControl.theSetupAPerformedStepLeft(module, request));
    }
    return new Answer(
        TheTrailRowASetupStepLeaves.theVerdictOf(outcome, HttpStatus.OK.value()).httpStatus(),
        new ControlError(String.valueOf(TheTrailRowASetupStepLeaves.theRefusalOf(outcome))));
  }

  static String theRouteAStepIsPerformedOn(String provider, String accountId, String step) {
    return "/__simulator/" + provider + "/accounts/" + accountId + "/setup/" + step;
  }

  private Answer theRefusalOfAnUnknownProvider() {
    return new Answer(
        HttpStatus.NOT_FOUND.value(), new ControlError(providers.theRefusalOfAnUnknownProvider()));
  }
}
