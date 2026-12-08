package dev.marcinromanowski.pspsim.kernel.spi;

public sealed interface SetupStepOutcome {

  record Performed(AccountSetup setup) implements SetupStepOutcome {}

  record RefusedByTheProvider(String inItsOwnWords) implements SetupStepOutcome {

    public RefusedByTheProvider {
      if (inItsOwnWords.isBlank()) {
        throw new IllegalArgumentException(
            "a provider that refused a setup step answers with the words its own contract refuses"
                + " it in, and an empty refusal tells a tester only that the step was not done");
      }
    }
  }

  record NoSuchStep(String theStepsItHas) implements SetupStepOutcome {

    public NoSuchStep {
      if (theStepsItHas.isBlank()) {
        throw new IllegalArgumentException(
            "a provider asked for a setup step it does not have names the steps it has, because a"
                + " tester who mistyped a key learns the right one from that answer");
      }
    }
  }

  record NoSuchAccount() implements SetupStepOutcome {}

  record NoSetupDeclared() implements SetupStepOutcome {}
}
