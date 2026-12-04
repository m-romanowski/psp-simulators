package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.idempotency.FingerprintedRequest;
import dev.marcinromanowski.pspsim.kernel.money.Amount;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioDecision;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRequest;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

final class PixChargeScenarios {
  private final ScenarioEngine scenarios;
  private final KeyedExchangeLog log;

  PixChargeScenarios(ScenarioEngine scenarios, KeyedExchangeLog log) {
    this.scenarios = scenarios;
    this.log = log;
  }

  AutraOperationResult decide(
      AutraApiCall call,
      AutraCallContext context,
      String accountUuid,
      String key,
      BigDecimal amount,
      @Nullable String address,
      String operation,
      Supplier<AutraOperationResult> action) {
    String flow =
        "pix-banking-charge:"
            + log.fingerprintOf(
                context.testRunId(),
                new FingerprintedRequest(
                    "POST",
                    AutraPixBanking.IMMEDIATE_PATH,
                    Map.of(
                        "accountId",
                        List.of(context.accountId()),
                        "accountUuid",
                        List.of(accountUuid),
                        "idempotencyKey",
                        List.of(key))));
    ScenarioDecision decision =
        scenarios.decide(
            new ScenarioRequest(
                ProviderId.of("autra"),
                context.testRunId(),
                flow,
                context.accountId(),
                null,
                address,
                null,
                null,
                Amount.of(amount.toString()),
                "BRL",
                operation,
                call.headers()));
    return switch (decision) {
      case ScenarioDecision.NoScenario _ -> action.get();
      case ScenarioDecision.Proceed matched -> action.get().proceededUnder(matched.scenarioId());
      case ScenarioDecision.Disrupt disrupted ->
          action.get().faultedBy(disrupted.scenarioId(), disrupted.fault());
      case ScenarioDecision.Preempt preempted ->
          AutraOperationResult.answeredInsteadOf(preempted.scenarioId(), preempted.answer());
      case ScenarioDecision.Fail failed ->
          throw new IllegalStateException(
              "Pix Banking charge scenarios accept no terminal failure code: "
                  + failed.providerCode());
      case ScenarioDecision.Pend pending -> throw pending.theOperationAnswersNoProcessingState();
    };
  }
}
