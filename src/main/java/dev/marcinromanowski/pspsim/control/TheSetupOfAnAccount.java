package dev.marcinromanowski.pspsim.control;

import dev.marcinromanowski.pspsim.control.ControlPayloads.ControlError;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
final class TheSetupOfAnAccount {

  static final String THE_ROUTE_A_SETUP_IS_READ_ON = "/accounts/{accountId}/setup";

  static final String THIS_RUN_HOLDS_NO_SETUP_FOR_THAT_ACCOUNT =
      "This run holds no one-time setup for that account: the provider declares none, or the run"
          + " configures no such account.";

  private final ProviderRegistry providers;
  private final TestRunId defaultTestRun;

  TheSetupOfAnAccount(
      ProviderRegistry providers,
      @Value("${simulator.default-test-run-id}") String defaultTestRunId) {
    this.providers = providers;
    this.defaultTestRun = TestRunId.of(defaultTestRunId);
  }

  record Answer(int status, Object body) {}

  Answer of(String provider, @Nullable String testRunId, String accountId) {
    SimulatorProvider module = providers.find(provider).orElse(null);
    if (module == null) {
      return new Answer(
          HttpStatus.NOT_FOUND.value(),
          new ControlError(providers.theRefusalOfAnUnknownProvider()));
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
}
