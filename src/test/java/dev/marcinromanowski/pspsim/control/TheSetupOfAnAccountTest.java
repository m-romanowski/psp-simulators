package dev.marcinromanowski.pspsim.control;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.control.ControlPayloads.ControlError;
import dev.marcinromanowski.pspsim.control.TheSetupOfAnAccount.Answer;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TheSetupOfAnAccountTest {

  private static final AccountSetup A_SETUP =
      new AccountSetup(
          "merchant-1",
          "One step.",
          List.of(
              new AccountSetup.SetupStep(
                  "Step 1. Register a key",
                  AccountSetup.StepState.TO_DO,
                  "No key yet.",
                  List.of())));

  private final SimulatorProvider module = mock(SimulatorProvider.class);

  private final TheSetupOfAnAccount setups;

  TheSetupOfAnAccountTest() {
    when(module.id()).thenReturn(ProviderId.of("aprovider"));
    setups = new TheSetupOfAnAccount(new ProviderRegistry(List.of(module)), "the-default-run");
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
}
