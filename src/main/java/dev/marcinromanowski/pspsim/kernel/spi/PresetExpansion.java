package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.scenario.NewScenarioRule;
import java.util.List;

public sealed interface PresetExpansion {

  record Rules(List<NewScenarioRule> rules, List<String> provisos) implements PresetExpansion {

    public Rules {
      if (rules.isEmpty()) {
        throw new IllegalArgumentException(
            "a preset that expands into no rule did nothing, and must be reported as one this"
                + " provider cannot express");
      }
      for (String proviso : provisos) {
        if (proviso.isBlank()) {
          throw new IllegalArgumentException(
              "a proviso of a preset says, in the provider's own words, what its rules do that"
                  + " the words read from them do not, and a blank one says nothing");
        }
      }
      rules = List.copyOf(rules);
      provisos = List.copyOf(provisos);
    }

    public Rules(List<NewScenarioRule> rules) {
      this(rules, List.of());
    }
  }

  record NotExpressible(String reason) implements PresetExpansion {

    public NotExpressible {
      if (reason.isBlank()) {
        throw new IllegalArgumentException(
            "a preset this provider cannot express must name what is missing");
      }
    }
  }
}
