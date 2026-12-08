package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class AccountSetupTest {

  private static final AccountSetup.SetupRow A_ROW =
      new AccountSetup.SetupRow(List.of(new AccountSetup.SetupFact("value", "key-1")));

  private static final AccountSetup.SetupStep A_STEP =
      new AccountSetup.SetupStep(
          "register-a-key",
          "Step 1. Register a key",
          AccountSetup.StepState.DONE,
          "One key.",
          List.of(A_ROW));

  @Test
  void a_module_that_declares_no_one_time_setup_answers_none_for_any_account() {
    assertThat(new ProviderDouble().accountSetup(TestRunId.of("run-a"), "merchant-1")).isEmpty();
  }

  @Test
  void a_setup_keeps_its_steps_rows_and_facts_in_the_order_the_provider_gave_them() {
    List<AccountSetup.SetupFact> facts = new ArrayList<>();
    facts.add(new AccountSetup.SetupFact("value", "key-1"));
    facts.add(new AccountSetup.SetupFact("status", "ACTIVE"));
    List<AccountSetup.SetupStep> steps = new ArrayList<>();
    steps.add(A_STEP);
    steps.add(
        new AccountSetup.SetupStep(
            "subscribe",
            "Step 2. Subscribe",
            AccountSetup.StepState.TO_DO,
            "Not subscribed.",
            List.of()));

    AccountSetup setup = new AccountSetup("merchant-1", "Two steps.", steps);
    AccountSetup.SetupRow row = new AccountSetup.SetupRow(facts);
    facts.clear();
    steps.clear();

    assertThat(setup.steps())
        .extracting(AccountSetup.SetupStep::title)
        .containsExactly("Step 1. Register a key", "Step 2. Subscribe");
    assertThat(row.facts())
        .containsExactly(
            new AccountSetup.SetupFact("value", "key-1"),
            new AccountSetup.SetupFact("status", "ACTIVE"));
  }

  @Test
  void a_setup_with_no_steps_still_says_why_there_is_nothing_to_set_up() {
    assertThat(new AccountSetup("merchant-1", "Nothing is configured.", List.of()).steps())
        .isEmpty();
    assertThatThrownBy(() -> new AccountSetup("merchant-1", " ", List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "an account's one-time setup must say in the provider's own words what it sets up, or"
                + " why there is nothing to set up, because a screen and a client reading no step"
                + " would otherwise be left with an empty answer");
  }

  @Test
  void a_step_names_itself_and_says_where_it_stands_in_words() {
    assertThatThrownBy(
            () ->
                new AccountSetup.SetupStep(
                    "register-a-key", "", AccountSetup.StepState.DONE, "One key.", List.of(A_ROW)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "a step of a one-time setup must carry the title its provider gives it, because a"
                + " screen prints that title and a tester matches it against the provider's own"
                + " guide");
    assertThatThrownBy(
            () ->
                new AccountSetup.SetupStep(
                    "register-a-key",
                    "Step 1. Register a key",
                    AccountSetup.StepState.DONE,
                    "\t",
                    List.of(A_ROW)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "step Step 1. Register a key must say in its provider's words where it stands, because"
                + " its state alone does not say what is missing or what was done");
  }

  @Test
  void a_row_carries_at_least_one_fact_and_each_fact_is_named() {
    assertThatThrownBy(() -> new AccountSetup.SetupRow(List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "a row of a setup step carries the facts the provider holds about one thing, and a row"
                + " carrying none prints as a blank block: a step holding nothing answers no row"
                + " at all");
    assertThatThrownBy(() -> new AccountSetup.SetupFact(" ", "key-1"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "a fact of a setup step must carry the name its provider gives it, because a screen"
                + " prints that name beside the value");
  }

  @Test
  void a_module_that_declares_no_one_time_setup_answers_that_it_declares_none_to_a_step() {
    assertThat(
            new ProviderDouble()
                .performSetupStep(
                    new SetupStepRequest(
                        TestRunId.of("run-a"),
                        "merchant-1",
                        "register-a-key",
                        new LinkedHashMap<>(),
                        ObjectOrigin.CONTROL_API)))
        .isEqualTo(new SetupStepOutcome.NoSetupDeclared());
  }

  @Test
  void a_step_key_is_what_one_path_segment_carries_as_written() {
    for (String key : List.of("pix-key", "A.b_c~1")) {
      assertThat(
              new AccountSetup.SetupStep(
                      key,
                      "Step 1. Register a key",
                      AccountSetup.StepState.DONE,
                      "One key.",
                      List.of())
                  .key())
          .isEqualTo(key);
    }
    for (String key : List.of("", "pix key", "pix/key", "pix%2Fkey", "klucz-\u00f3")) {
      assertThatThrownBy(
              () ->
                  new AccountSetup.SetupStep(
                      key,
                      "Step 1. Register a key",
                      AccountSetup.StepState.DONE,
                      "One key.",
                      List.of()))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage(
              "a step of a one-time setup carries a key made of letters, digits, '.', '_', '~' and"
                  + " '-', because a client and a screen perform the step by naming that key as one"
                  + " segment of a path, and this one is "
                  + key);
    }
  }

  @Test
  void a_step_key_is_never_a_dot_segment_a_path_resolves_away() {
    for (String key : List.of(".", "..")) {
      assertThatThrownBy(
              () ->
                  new AccountSetup.SetupStep(
                      key,
                      "Step 1. Register a key",
                      AccountSetup.StepState.DONE,
                      "One key.",
                      List.of()))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage(
              "a step of a one-time setup carries a key other than '.' and '..', because a path"
                  + " resolves those segments away and no client could name the step, and this"
                  + " one is "
                  + key);
    }
    assertThat(
            new AccountSetup.SetupStep(
                    "...",
                    "Step 1. Register a key",
                    AccountSetup.StepState.DONE,
                    "One key.",
                    List.of())
                .key())
        .isEqualTo("...");
  }

  @Test
  void two_steps_of_one_setup_never_share_a_key() {
    assertThatThrownBy(
            () ->
                new AccountSetup(
                    "merchant-1",
                    "Two steps.",
                    List.of(
                        A_STEP,
                        new AccountSetup.SetupStep(
                            "register-a-key",
                            "Step 2. Subscribe",
                            AccountSetup.StepState.TO_DO,
                            "Not subscribed.",
                            List.of()))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "the one-time setup of merchant-1 carries two steps under the key register-a-key, and"
                + " a client performing a step names it by that key alone");
  }
}
