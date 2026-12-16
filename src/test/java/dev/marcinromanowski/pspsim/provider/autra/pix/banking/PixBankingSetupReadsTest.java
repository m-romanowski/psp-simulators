package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;

class PixBankingSetupReadsTest {
  private static final TestRunId RUN = TestRunId.of("banking-setup-unit");
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final Instant CREATED = Instant.parse("2026-12-08T10:00:00Z");
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixKeys keys = mock(PixKeys.class);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final PixBankingSecrets secrets = mock(PixBankingSecrets.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          keys,
          subscriptions,
          secrets,
          mock(IdGenerator.class),
          units,
          mock(PixCharges.class),
          mock(KeyedExchangeLog.class),
          "https://simulator.example",
          new PixChargePage(new SpringTemplateEngine(), new StaticApplicationContext()),
          new ScenarioEngine(new InMemoryScenarioRules()),
          mock(PixReceipts.class),
          mock(WebhookDispatcher.class),
          mock(PixReversals.class));

  @Test
  void an_account_whose_banking_cannot_be_locked_reads_as_banking_not_configured() {
    assertThat(banking.setup(RUN, "merchant")).isEqualTo(PixBankingSetup.notConfigured("merchant"));
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void a_configured_account_reads_its_own_keys_subscription_and_active_secret() {
    PixSubscription subscription =
        new PixSubscription(
            "sub-1",
            "tenant",
            "https://merchant.example/pix",
            List.of("*"),
            true,
            CREATED,
            CREATED);
    PixKey key = new PixKey("key-1", BANK, CREATED);
    when(accounts.lock(RUN, "merchant"))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    BANK, "tenant", "12345678000190", "owner-0001", Set.of())));
    when(keys.of(RUN, "merchant")).thenReturn(List.of(key));
    when(subscriptions.find(RUN, "merchant")).thenReturn(Optional.of(subscription));
    when(secrets.theActiveSecret(RUN, "merchant"))
        .thenReturn(PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET);

    AccountSetup setup = banking.setup(RUN, "merchant");

    assertThat(setup)
        .isEqualTo(
            PixBankingSetup.of(
                "merchant",
                new PixBankingAccounts.Account(
                    BANK, "tenant", "12345678000190", "owner-0001", Set.of()),
                List.of(key),
                subscription,
                PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET));
    assertThat(setup.steps())
        .extracting(AccountSetup.SetupStep::state)
        .containsExactly(AccountSetup.StepState.DONE, AccountSetup.StepState.DONE);
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void a_configured_account_with_no_subscription_reads_step_two_to_do() {
    when(accounts.lock(RUN, "merchant"))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    BANK, "tenant", "12345678000190", "owner-0001", Set.of())));
    when(keys.of(RUN, "merchant")).thenReturn(List.of());
    when(subscriptions.find(RUN, "merchant")).thenReturn(Optional.empty());
    when(secrets.theActiveSecret(RUN, "merchant")).thenReturn(PixBankingSecrets.Active.NONE);

    assertThat(banking.setup(RUN, "merchant").steps())
        .extracting(AccountSetup.SetupStep::state)
        .containsExactly(AccountSetup.StepState.TO_DO, AccountSetup.StepState.TO_DO);
  }

  @Test
  void a_charge_is_offered_the_keys_this_run_registered_on_the_account() {
    when(keys.of(RUN, "merchant")).thenReturn(List.of(new PixKey("key-1", BANK, CREATED)));

    assertThat(banking.theActiveKeys(RUN, "merchant"))
        .containsExactly(
            new AValueAFieldOffers(
                "key-1", "ACTIVE EVP key of " + BANK + ", created 2026-12-08T10:00:00Z"));
    assertThat(AutraPixBanking.suggestsTheActiveKeysFor("pixKey")).isTrue();
    assertThat(AutraPixBanking.suggestsTheActiveKeysFor("originalEndToEnd")).isFalse();
  }
}
