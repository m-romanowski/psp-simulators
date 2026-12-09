package dev.marcinromanowski.pspsim.kernel.spi;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public record AccountSetup(String accountId, String summary, List<AccountSetup.SetupStep> steps) {

  public enum StepState {
    DONE,
    TO_DO
  }

  public record SetupFact(String name, String value) {

    public SetupFact {
      if (name.isBlank()) {
        throw new IllegalArgumentException(
            "a fact of a setup step must carry the name its provider gives it, because a screen"
                + " prints that name beside the value");
      }
    }
  }

  public record SetupRow(List<SetupFact> facts) {

    public SetupRow {
      if (facts.isEmpty()) {
        throw new IllegalArgumentException(
            "a row of a setup step carries the facts the provider holds about one thing, and a row"
                + " carrying none prints as a blank block: a step holding nothing answers no row"
                + " at all");
      }
      facts = List.copyOf(facts);
    }
  }

  public record SetupStep(
      String key, String title, StepState state, String summary, List<SetupRow> rows) {

    private static final Pattern WHAT_ONE_SEGMENT_OF_A_PATH_CARRIES_AS_WRITTEN =
        Pattern.compile("[A-Za-z0-9._~-]+");

    public SetupStep {
      if (!WHAT_ONE_SEGMENT_OF_A_PATH_CARRIES_AS_WRITTEN.matcher(key).matches()) {
        throw new IllegalArgumentException(
            "a step of a one-time setup carries a key made of letters, digits, '.', '_', '~' and"
                + " '-', because a client and a screen perform the step by naming that key as one"
                + " segment of a path, and this one is "
                + key);
      }
      if (key.equals(".") || key.equals("..")) {
        throw new IllegalArgumentException(
            "a step of a one-time setup carries a key other than '.' and '..', because a path"
                + " resolves those segments away and no client could name the step, and this one is "
                + key);
      }
      if (title.isBlank()) {
        throw new IllegalArgumentException(
            "a step of a one-time setup must carry the title its provider gives it, because a"
                + " screen prints that title and a tester matches it against the provider's own"
                + " guide");
      }
      if (summary.isBlank()) {
        throw new IllegalArgumentException(
            "step "
                + title
                + " must say in its provider's words where it stands, because its state alone"
                + " does not say what is missing or what was done");
      }
      rows = List.copyOf(rows);
    }
  }

  public AccountSetup {
    if (summary.isBlank()) {
      throw new IllegalArgumentException(
          "an account's one-time setup must say in the provider's own words what it sets up, or"
              + " why there is nothing to set up, because a screen and a client reading no step"
              + " would otherwise be left with an empty answer");
    }
    Set<String> keys = new HashSet<>();
    for (SetupStep step : steps) {
      if (!keys.add(step.key())) {
        throw new IllegalArgumentException(
            "the one-time setup of "
                + accountId
                + " carries two steps under the key "
                + step.key()
                + ", and a client performing a step names it by that key alone");
      }
    }
    steps = List.copyOf(steps);
  }
}
