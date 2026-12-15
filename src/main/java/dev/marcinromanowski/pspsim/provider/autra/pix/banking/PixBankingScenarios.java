package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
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
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

final class PixBankingScenarios {
  private final ScenarioEngine scenarios;
  private final KeyedExchangeLog log;

  PixBankingScenarios(ScenarioEngine scenarios, KeyedExchangeLog log) {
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
    ScenarioDecision decision =
        decision(
            call,
            context,
            "pix-banking-charge:",
            AutraPixBanking.IMMEDIATE_PATH,
            accountUuid,
            key,
            amount,
            address,
            operation);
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

  AutraOperationResult reverse(
      AutraApiCall call,
      AutraCallContext context,
      String accountUuid,
      String businessKey,
      BigDecimal amount,
      Function<PixReversalLanding, AutraOperationResult> action) {
    ScenarioDecision decision =
        decision(
            call,
            context,
            "pix-banking-reversal:",
            AutraPixBanking.REVERSALS_PATH,
            accountUuid,
            businessKey,
            amount,
            null,
            PixBankingDeclarations.REVERSE);
    return switch (decision) {
      case ScenarioDecision.NoScenario _ -> action.apply(PixReversalLanding.atAcceptance());
      case ScenarioDecision.Proceed matched ->
          action
              .apply(PixReversalLanding.completedInTheResponse())
              .proceededUnder(matched.scenarioId());
      case ScenarioDecision.Disrupt disrupted ->
          action
              .apply(PixReversalLanding.atAcceptance())
              .faultedBy(disrupted.scenarioId(), disrupted.fault());
      case ScenarioDecision.Preempt preempted ->
          AutraOperationResult.answeredInsteadOf(preempted.scenarioId(), preempted.answer());
      case ScenarioDecision.Fail failed ->
          action
              .apply(PixReversalLanding.rejectedWith(failed.providerCode()))
              .proceededUnder(failed.scenarioId());
      case ScenarioDecision.Pend pending -> settled(action.apply(landingOf(pending)), pending);
    };
  }

  private static PixReversalLanding landingOf(ScenarioDecision.Pend pending) {
    if (pending.fault() == null) {
      return PixReversalLanding.settlingAfter(pending.settlesAfter(), pending.providerCode());
    }
    if (pending.providerCode() != null) {
      throw new IllegalStateException(
          "A faulted settling Pix Banking reversal carries no providerCode, because "
              + PixBankingDeclarations.AN_UNCONFIRMED_REVERSAL_COMPLETES);
    }
    return PixReversalLanding.unconfirmedUntil(pending.settlesAfter());
  }

  private static AutraOperationResult settled(
      AutraOperationResult result, ScenarioDecision.Pend pending) {
    TransportFault fault = pending.fault();
    return fault == null
        ? result.proceededUnder(pending.scenarioId())
        : result.faultedBy(pending.scenarioId(), fault);
  }

  private ScenarioDecision decision(
      AutraApiCall call,
      AutraCallContext context,
      String space,
      String path,
      String accountUuid,
      String key,
      BigDecimal amount,
      @Nullable String address,
      String operation) {
    String flow =
        space
            + log.fingerprintOf(
                context.testRunId(),
                new FingerprintedRequest(
                    "POST",
                    path,
                    Map.of(
                        "accountId",
                        List.of(context.accountId()),
                        "accountUuid",
                        List.of(accountUuid),
                        "idempotencyKey",
                        List.of(key))));
    return scenarios.decide(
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
  }
}
