package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.fault.FaultedDelivery;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import org.jspecify.annotations.Nullable;

public record AutraOperationResult(
    ProviderOutcome outcome,
    @Nullable String providerObjectId,
    @Nullable RefusalSubject refusal,
    @Nullable String scenarioId,
    @Nullable TransportFault fault,
    @Nullable FaultedDelivery insteadOfTheOperation,
    AutraBody body) {

  public static AutraOperationResult succeeded(@Nullable String providerObjectId, AutraBody body) {
    return new AutraOperationResult(
        ProviderOutcome.SUCCESS, providerObjectId, null, null, null, null, body);
  }

  public static AutraOperationResult failed(RefusalSubject refusal, AutraBody body) {
    return new AutraOperationResult(
        ProviderOutcome.FAILURE,
        refusal.theObjectItNames().orElse(null),
        refusal,
        null,
        null,
        null,
        body);
  }

  public static AutraOperationResult answeredInsteadOf(String scenarioId, FaultedDelivery answer) {
    return new AutraOperationResult(
        ProviderOutcome.UNKNOWN, null, null, scenarioId, null, answer, AutraBody.nothingRendered());
  }

  public AutraOperationResult declinedBy(String scenarioId) {
    return new AutraOperationResult(
        outcome, providerObjectId, refusal, scenarioId, fault, insteadOfTheOperation, body);
  }

  public AutraOperationResult proceededUnder(String scenarioId) {
    if (outcome == ProviderOutcome.FAILURE) {
      return this;
    }
    return new AutraOperationResult(
        outcome, providerObjectId, refusal, scenarioId, fault, insteadOfTheOperation, body);
  }

  public AutraOperationResult faultedBy(String scenarioId, TransportFault fault) {
    return new AutraOperationResult(
        outcome, providerObjectId, refusal, scenarioId, fault, insteadOfTheOperation, body);
  }
}
