package dev.marcinromanowski.pspsim.control;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.RecordedActions;
import dev.marcinromanowski.pspsim.control.ControlPayloads.ControlError;
import dev.marcinromanowski.pspsim.control.TheSetupOfAnAccount.Answer;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepRequest;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TheSetupOfAnAccountTest {

  private static final AccountSetup A_SETUP =
      new AccountSetup(
          "merchant-1",
          "One step.",
          List.of(
              new AccountSetup.SetupStep(
                  "register-a-key",
                  "Step 1. Register a key",
                  AccountSetup.StepState.TO_DO,
                  "No key yet.",
                  List.of())));

  private final SimulatorProvider module = mock(SimulatorProvider.class);

  private final RecordedActions recorded = new RecordedActions();

  private final TheSetupOfAnAccount setups;

  TheSetupOfAnAccountTest() {
    when(module.id()).thenReturn(ProviderId.of("aprovider"));
    setups =
        new TheSetupOfAnAccount(
            new ProviderRegistry(List.of(module)), recorded.asTrail(), "the-default-run");
  }

  private static SetupStepRequest asked(String run, String step, Map<String, String> fields) {
    return new SetupStepRequest(
        TestRunId.of(run),
        "merchant-1",
        step,
        new LinkedHashMap<>(fields),
        ObjectOrigin.CONTROL_API);
  }

  @Test
  void the_setup_a_provider_reads_for_an_account_is_answered_as_it_was_read() {
    when(module.accountSetup(TestRunId.of("a-run"), "merchant-1")).thenReturn(Optional.of(A_SETUP));

    assertThat(setups.of("aprovider", "a-run", "merchant-1")).isEqualTo(new Answer(200, A_SETUP));
  }

  @Test
  void a_request_naming_no_run_reads_the_default_run() {
    when(module.accountSetup(TestRunId.of("the-default-run"), "merchant-1"))
        .thenReturn(Optional.of(A_SETUP));

    assertThat(setups.of("aprovider", null, "merchant-1")).isEqualTo(new Answer(200, A_SETUP));
  }

  @Test
  void an_account_with_no_setup_is_not_found_in_words_that_say_both_reasons() {
    assertThat(setups.of("aprovider", "a-run", "merchant-1"))
        .isEqualTo(
            new Answer(
                404,
                new ControlError(
                    "This run holds no one-time setup for that account: the provider declares"
                        + " none, or the run configures no such account.")));
  }

  @Test
  void an_unknown_provider_is_not_found_and_a_malformed_run_is_refused() {
    assertThat(setups.of("nobody", "a-run", "merchant-1"))
        .isEqualTo(
            new Answer(
                404, new ControlError("unknown provider; this simulator knows [aprovider]")));
    Answer refused = setups.of("aprovider", "not a run", "merchant-1");
    assertThat(refused.status()).isEqualTo(400);
    assertThat(((ControlError) refused.body()).message()).startsWith("testRunId must match ");
  }

  @Test
  void a_performed_step_answers_the_setup_as_read_after_it_and_records_the_route_it_came_on() {
    LinkedHashMap<String, String> fields = new LinkedHashMap<>();
    fields.put("url", "https://merchant.example/pix");
    fields.put("eventTypes", "*");
    when(module.performSetupStep(asked("a-run", "register-a-key", fields)))
        .thenReturn(new SetupStepOutcome.Performed());
    when(module.accountSetup(TestRunId.of("a-run"), "merchant-1")).thenReturn(Optional.of(A_SETUP));

    assertThat(setups.performed("aprovider", "a-run", "merchant-1", "register-a-key", fields))
        .isEqualTo(new Answer(200, A_SETUP));

    AuditRecord row = recorded.written().getFirst();
    assertThat(recorded.written()).hasSize(1);
    assertThat(row.path())
        .isEqualTo("/__simulator/aprovider/accounts/merchant-1/setup/register-a-key");
    assertThat(row.httpStatus()).isEqualTo(200);
    assertThat(row.origin()).isEqualTo(ObjectOrigin.CONTROL_API);
    assertThat(row.testRunId()).isEqualTo(TestRunId.of("a-run"));
    assertThat(row.sanitizedBody()).containsEntry("fieldsSupplied", List.of("url", "eventTypes"));
  }

  @Test
  void a_step_with_no_body_and_no_run_is_performed_with_no_field_on_the_default_run() {
    when(module.performSetupStep(asked("the-default-run", "register-a-key", Map.of())))
        .thenReturn(new SetupStepOutcome.Performed());
    when(module.accountSetup(TestRunId.of("the-default-run"), "merchant-1"))
        .thenReturn(Optional.of(A_SETUP));

    assertThat(setups.performed("aprovider", null, "merchant-1", "register-a-key", null))
        .isEqualTo(new Answer(200, A_SETUP));
  }

  @Test
  void a_step_performed_by_a_provider_that_then_reads_no_setup_is_recorded_before_the_defect() {
    when(module.performSetupStep(asked("a-run", "register-a-key", Map.of())))
        .thenReturn(new SetupStepOutcome.Performed());

    assertThatThrownBy(
            () -> setups.performed("aprovider", "a-run", "merchant-1", "register-a-key", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("provider aprovider performed step register-a-key");
    assertThat(recorded.written())
        .singleElement()
        .satisfies(row -> assertThat(row.httpStatus()).isEqualTo(200));
  }

  @Test
  void a_refusal_by_the_provider_is_answered_422_in_its_words() {
    when(module.performSetupStep(asked("a-run", "register-a-key", Map.of())))
        .thenReturn(new SetupStepOutcome.RefusedByTheProvider("no banking on this account"));

    assertThat(setups.performed("aprovider", "a-run", "merchant-1", "register-a-key", Map.of()))
        .isEqualTo(new Answer(422, new ControlError("no banking on this account")));
    assertThat(recorded.written().getFirst().httpStatus()).isEqualTo(422);
  }

  @Test
  void an_account_or_step_that_is_not_there_is_answered_404_as_it_is_recorded() {
    Map<SetupStepOutcome, String> notThere =
        Map.of(
            new SetupStepOutcome.NoSuchAccount(),
            "this test run configures no account of this provider under that accountId, so there"
                + " is no one-time setup to perform a step of",
            new SetupStepOutcome.NoSuchStep("the setup has a step register-a-key"),
            "the setup has a step register-a-key",
            new SetupStepOutcome.NoSetupDeclared(),
            "this provider declares no one-time setup, so there is no step to perform");
    notThere.forEach(
        (outcome, words) -> {
          when(module.performSetupStep(asked("a-run", "a-step", Map.of()))).thenReturn(outcome);
          assertThat(setups.performed("aprovider", "a-run", "merchant-1", "a-step", Map.of()))
              .isEqualTo(new Answer(404, new ControlError(words)));
        });
    assertThat(recorded.written()).extracting(AuditRecord::httpStatus).containsOnly(404);
  }

  @Test
  void an_unknown_provider_is_not_found_and_nothing_is_asked_or_recorded() {
    assertThat(setups.performed("nobody", "a-run", "merchant-1", "register-a-key", Map.of()))
        .isEqualTo(
            new Answer(
                404, new ControlError("unknown provider; this simulator knows [aprovider]")));
    assertThat(recorded.written()).isEmpty();
  }

  @Test
  void a_malformed_run_is_refused_400_before_the_provider_and_recorded_as_rejected() {
    Answer refused =
        setups.performed("aprovider", "not a run", "merchant-1", "register-a-key", Map.of());

    assertThat(refused.status()).isEqualTo(400);
    assertThat(((ControlError) refused.body()).message()).startsWith("testRunId must match ");
    AuditRecord row = recorded.written().getFirst();
    assertThat(recorded.written()).hasSize(1);
    assertThat(row.httpStatus()).isEqualTo(400);
    assertThat(row.path())
        .isEqualTo("/__simulator/aprovider/accounts/merchant-1/setup/register-a-key");
    assertThat(row.sanitizedBody().get("refusedBecause").getFirst())
        .startsWith("testRunId must match ");
    verify(module, never()).performSetupStep(any());
  }

  @Test
  void a_field_key_holding_a_nul_reaches_the_provider_whose_refusal_is_answered_and_recorded() {
    when(module.performSetupStep(asked("a-run", "register-a-key", Map.of("u\u0000rl", "x"))))
        .thenReturn(new SetupStepOutcome.RefusedByTheProvider("no field u\u0000rl here"));

    assertThat(
            setups.performed(
                "aprovider", "a-run", "merchant-1", "register-a-key", Map.of("u\u0000rl", "x")))
        .isEqualTo(new Answer(422, new ControlError("no field u\u0000rl here")));
    assertThat(recorded.written())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.httpStatus()).isEqualTo(422);
              assertThat(row.sanitizedBody()).containsEntry("fieldsSupplied", List.of("u\u0000rl"));
            });
  }
}
