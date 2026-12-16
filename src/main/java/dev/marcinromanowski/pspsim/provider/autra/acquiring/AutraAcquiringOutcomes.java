package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class AutraAcquiringOutcomes {

  private AutraAcquiringOutcomes() {}

  public static OriginationOutcome outcomeOf(
      AutraOperationResult result, Supplier<String> whatExistsNow) {
    if (result.outcome() == ProviderOutcome.UNKNOWN) {
      return new OriginationOutcome.AnsweredByAScenarioInstead(String.valueOf(result.scenarioId()));
    }
    if (result.outcome() != ProviderOutcome.SUCCESS) {
      return new OriginationOutcome.RefusedByTheProvider(
          theWordsOf(result), result.scenarioId(), result.providerObjectId());
    }
    return new OriginationOutcome.Originated(
        String.valueOf(result.providerObjectId()), whatExistsNow.get(), result.scenarioId());
  }

  public static String theWordsOf(AutraOperationResult result) {
    Map<String, List<String>> answered = result.body().fields();
    return "provider autra answered HTTP "
        + result.body().httpStatus()
        + " with "
        + AutraFields.ERRORS
        + "[]."
        + AutraFields.CODE
        + "="
        + firstOf(answered, AutraFields.ERRORS + "." + AutraFields.CODE)
        + " and "
        + AutraFields.MSG
        + "="
        + firstOf(answered, AutraFields.ERRORS + "." + AutraFields.MSG);
  }

  private static String firstOf(Map<String, List<String>> answered, String field) {
    return answered.getOrDefault(field, List.of()).stream().findFirst().orElse("");
  }
}
