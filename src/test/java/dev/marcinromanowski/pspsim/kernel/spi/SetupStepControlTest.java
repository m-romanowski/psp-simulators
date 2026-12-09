package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.RecordedActions;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SetupStepControlTest {

  private static final TestRunId RUN = TestRunId.of("run-a");

  private static final String PATH = "/ui/accounts/setup";

  private static final SetupStepRequest A_REQUEST =
      new SetupStepRequest(RUN, "merchant-1", "pix-key", new LinkedHashMap<>(), ObjectOrigin.UI);

  private final SimulatorProvider module = mock(SimulatorProvider.class);

  private final RecordedActions recorded = new RecordedActions();

  SetupStepControlTest() {
    when(module.id()).thenReturn(ProviderId.of("aprovider"));
  }

  @Test
  void a_step_the_provider_performed_is_answered_and_recorded_once_with_the_status_given() {
    SetupStepOutcome performed = new SetupStepOutcome.Performed();
    when(module.performSetupStep(A_REQUEST)).thenReturn(performed);

    assertThat(SetupStepControl.perform(module, A_REQUEST, recorded.asTrail(), PATH, 302))
        .isSameAs(performed);
    verify(module, never()).accountSetup(any(), any());

    assertThat(recorded.written()).hasSize(1);
    AuditRecord row = recorded.written().getFirst();
    assertThat(row.httpStatus()).isEqualTo(302);
    assertThat(row.path()).isEqualTo(PATH);
    assertThat(row.method()).isEqualTo("POST");
    assertThat(row.origin()).isEqualTo(ObjectOrigin.UI);
    assertThat(row.accountId()).isEqualTo("merchant-1");
    assertThat(row.provider()).isEqualTo(ProviderId.of("aprovider"));
  }

  @Test
  void a_step_the_provider_refused_is_answered_and_recorded_as_refused() {
    SetupStepOutcome refused = new SetupStepOutcome.RefusedByTheProvider("not configured");
    when(module.performSetupStep(A_REQUEST)).thenReturn(refused);

    assertThat(SetupStepControl.perform(module, A_REQUEST, recorded.asTrail(), PATH, 302))
        .isSameAs(refused);

    assertThat(recorded.written())
        .singleElement()
        .satisfies(row -> assertThat(row.httpStatus()).isEqualTo(422));
  }

  @Test
  void the_setup_a_performed_step_left_is_read_for_the_run_and_account_the_request_named() {
    AccountSetup after = new AccountSetup("merchant-1", "Done.", List.of());
    when(module.accountSetup(RUN, "merchant-1")).thenReturn(Optional.of(after));

    assertThat(SetupStepControl.theSetupAPerformedStepLeft(module, A_REQUEST)).isSameAs(after);
  }

  @Test
  void a_provider_that_performed_a_step_and_then_reads_no_setup_is_a_defect() {
    when(module.accountSetup(RUN, "merchant-1")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> SetupStepControl.theSetupAPerformedStepLeft(module, A_REQUEST))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "provider aprovider performed step pix-key for account merchant-1 and then read no"
                + " setup for that account, so there is no setup to answer");
  }
}
