package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioDecision;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.function.Function;
import java.util.function.Supplier;

public final class AutraAcquiringScenarios {

  private AutraAcquiringScenarios() {}

  public static AutraOperationResult decidedBy(
      ScenarioDecision decision,
      Supplier<AutraOperationResult> operation,
      Function<String, AutraOperationResult> decline) {
    return switch (decision) {
      case ScenarioDecision.NoScenario _ -> operation.get();
      case ScenarioDecision.Proceed matched -> operation.get().proceededUnder(matched.scenarioId());
      case ScenarioDecision.Disrupt disrupted ->
          operation.get().faultedBy(disrupted.scenarioId(), disrupted.fault());
      case ScenarioDecision.Preempt preempted ->
          AutraOperationResult.answeredInsteadOf(preempted.scenarioId(), preempted.answer());
      case ScenarioDecision.Fail declined ->
          decline.apply(declined.providerCode()).declinedBy(declined.scenarioId());
      case ScenarioDecision.Pend pending -> throw pending.theOperationAnswersNoProcessingState();
    };
  }
}
