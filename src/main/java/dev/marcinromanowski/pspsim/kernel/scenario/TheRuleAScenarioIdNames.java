package dev.marcinromanowski.pspsim.kernel.scenario;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

public final class TheRuleAScenarioIdNames {

  private TheRuleAScenarioIdNames() {}

  public static Optional<ScenarioRule> find(
      ScenarioRules rules, ProviderId provider, TestRunId testRunId, String scenarioId) {
    if (!ANulCharacter.isAbsentFrom(scenarioId)) {
      return Optional.empty();
    }
    return rules.find(provider, testRunId, scenarioId);
  }

  public static boolean remove(
      ScenarioRules rules, ProviderId provider, TestRunId testRunId, String scenarioId) {
    if (!ANulCharacter.isAbsentFrom(scenarioId)) {
      return false;
    }
    return rules.remove(provider, testRunId, scenarioId);
  }
}
