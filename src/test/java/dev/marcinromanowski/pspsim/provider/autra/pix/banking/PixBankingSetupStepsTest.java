package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PixBankingSetupStepsTest {
  private static final TestRunId RUN = TestRunId.of("banking-setup-steps");
  private static final String ACCOUNT = "merchant";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String GENERATED = "00112233-4455-6677-8899-aabbccddeeff";
  private static final String URL = "https://merchant.example/pix";
  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00.123456789Z");
  private static final Instant STORED = Instant.parse("2026-12-08T10:00:00.123456Z");
  private static final String NOT_CONFIGURED =
      "Pix Banking is not configured on this account. It names no bankingAccountUuid and"
          + " tenantId, so there is no Pix key or webhook subscription to set up.";
  private static final String NO_SECRET_IS_ACTIVE =
      "No signing secret is active for this account, and this step never generates one, because"
          + " a generated secret would be shown nowhere. Set webhookSecret on the account on the"
          + " Configuration screen, or subscribe with PUT /v1/banking/webhooks/pix-payments"
          + " through Autra's Banking API, which answers the secret it generates once.";
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixKeys keys = mock(PixKeys.class);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final PixBankingSecrets secrets = mock(PixBankingSecrets.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          keys,
          subscriptions,
          secrets,
          ids,
          units,
          mock(PixCharges.class),
          mock(KeyedExchangeLog.class),
          "https://simulator.example",
          mock(PixChargePage.class),
          new ScenarioEngine(new InMemoryScenarioRules()),
          mock(PixReceipts.class),
          mock(WebhookDispatcher.class),
          mock(PixReversals.class));

  PixBankingSetupStepsTest() {
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(secrets.theActiveSecret(RUN, ACCOUNT))
        .thenReturn(PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET);
  }

  private void banking() {
    when(accounts.lock(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    BANK, TENANT, "12345678000190", "owner-0001", Set.of())));
  }

  private static SetupStepRequest step(String step, Map<String, String> fields) {
    return new SetupStepRequest(RUN, ACCOUNT, step, new LinkedHashMap<>(fields), ObjectOrigin.UI);
  }

  private static SequencedMap<String, String> fields(String... pairs) {
    LinkedHashMap<String, String> fields = new LinkedHashMap<>();
    for (int at = 0; at < pairs.length; at += 2) {
      fields.put(pairs[at], pairs[at + 1]);
    }
    return fields;
  }

  @Test
  void the_key_step_creates_an_active_evp_key_under_the_locked_account_and_reads_it_back() {
    banking();
    PixKey created = new PixKey(GENERATED, BANK, STORED);
    when(keys.insertIfAbsent(RUN, ACCOUNT, created)).thenReturn(true);
    when(keys.of(RUN, ACCOUNT)).thenReturn(List.of(created));

    SetupStepOutcome outcome = banking.performSetupStep(step("pix-key", Map.of()), NOW);

    assertThat(outcome).isEqualTo(new SetupStepOutcome.Performed());
    verify(keys).insertIfAbsent(RUN, ACCOUNT, created);
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
    AccountSetup after = banking.setup(RUN, ACCOUNT);
    assertThat(after.accountId()).isEqualTo(ACCOUNT);
    assertThat(after.steps())
        .extracting(AccountSetup.SetupStep::key, AccountSetup.SetupStep::state)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("pix-key", AccountSetup.StepState.DONE),
            org.assertj.core.groups.Tuple.tuple("pix-webhook", AccountSetup.StepState.TO_DO));
    assertThat(after.steps().getFirst().rows().getFirst().facts().getFirst())
        .isEqualTo(new AccountSetup.SetupFact("value", GENERATED));
  }

  @Test
  void the_key_step_takes_the_type_field_the_key_route_takes_and_nothing_else() {
    banking();
    PixKey created = new PixKey(GENERATED, BANK, STORED);
    when(keys.insertIfAbsent(RUN, ACCOUNT, created)).thenReturn(true);

    assertThat(banking.performSetupStep(step("pix-key", fields("type", "EVP")), NOW))
        .isInstanceOf(SetupStepOutcome.Performed.class);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          type | CPF | Autra Banking answered HTTP 400: {"errors":[{"code":"INVALID_KEY_TYPE","msg":"This simulator supports only EVP keys."}]}
          value | 123 | Autra Banking answered HTTP 400: {"errors":[{"code":"BAD_REQUEST","msg":"This simulator accepts only the type field."}]}
          """)
  void the_key_step_refuses_what_the_key_route_refuses_and_creates_nothing(
      String field, String value, String words) {
    banking();

    assertThat(banking.performSetupStep(step("pix-key", fields(field, value)), NOW))
        .isEqualTo(new SetupStepOutcome.RefusedByTheProvider(words));
    verify(keys, never()).insertIfAbsent(any(), anyString(), any());
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.DISCARDED);
  }

  @Test
  void the_webhook_step_subscribes_keeping_the_active_secret_and_reads_the_subscription_back() {
    banking();
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(true);
    PixSubscription saved =
        new PixSubscription(
            GENERATED,
            TENANT,
            URL,
            List.of("pix_payment.received", "pix_payment.failed"),
            true,
            STORED,
            STORED);
    when(subscriptions.find(RUN, ACCOUNT)).thenReturn(Optional.empty());
    org.mockito.Mockito.doAnswer(
            saving -> {
              when(subscriptions.find(RUN, ACCOUNT)).thenReturn(Optional.of(saved));
              return null;
            })
        .when(subscriptions)
        .save(RUN, ACCOUNT, saved);

    SetupStepOutcome outcome =
        banking.performSetupStep(
            step(
                "pix-webhook",
                fields("url", URL, "eventTypes", " pix_payment.received , pix_payment.failed")),
            NOW);

    verify(subscriptions).save(RUN, ACCOUNT, saved);
    verify(secrets).keepTheActive(RUN, ACCOUNT);
    verify(secrets, never()).reuseOrReplace(any(), anyString(), any());
    assertThat(outcome).isEqualTo(new SetupStepOutcome.Performed());
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
    AccountSetup after = banking.setup(RUN, ACCOUNT);
    assertThat(after.steps().get(1).state()).isEqualTo(AccountSetup.StepState.DONE);
    assertThat(after.steps().get(1).rows().getFirst().facts())
        .contains(
            new AccountSetup.SetupFact("url", URL),
            new AccountSetup.SetupFact("signing secret", "active, the configured webhookSecret"));
  }

  @Test
  void the_webhook_step_refuses_the_reversal_event_by_name_as_the_put_does_until_it_is_incubated() {
    banking();

    assertThat(
            banking.performSetupStep(
                step("pix-webhook", fields("url", URL, "eventTypes", "pix_reversal.completed")),
                NOW))
        .isEqualTo(
            new SetupStepOutcome.RefusedByTheProvider(
                "Autra Banking answered HTTP 400: {\"errors\":[{\"code\":\"INVALID_EVENT_TYPE\","
                    + "\"msg\":\"pix_reversal.completed cannot be subscribed to by name yet."
                    + " Subscribe with * to receive it.\"}]}"));
    verify(subscriptions, never()).save(any(), anyString(), any());
    verify(secrets, never()).keepTheActive(any(), anyString());

    when(accounts.lock(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    BANK,
                    TENANT,
                    "12345678000190",
                    "owner-0001",
                    Set.of(AutraIncubatingFeature.REVERSAL_EVENT_FILTER))));
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(true);
    assertThat(
            banking.performSetupStep(
                step("pix-webhook", fields("url", URL, "eventTypes", "pix_reversal.completed")),
                NOW))
        .isEqualTo(new SetupStepOutcome.Performed());
  }

  @Test
  void the_webhook_step_left_without_event_types_subscribes_to_every_event_as_the_put_does() {
    banking();
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(true);

    banking.performSetupStep(step("pix-webhook", fields("url", URL, "eventTypes", " ")), NOW);

    verify(subscriptions)
        .save(
            RUN,
            ACCOUNT,
            new PixSubscription(GENERATED, TENANT, URL, List.of("*"), true, STORED, STORED));
  }

  @Test
  void the_webhook_step_turns_a_subscription_off_and_keeps_its_identity_as_the_put_does() {
    banking();
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(true);
    Instant created = Instant.parse("2026-12-01T09:00:00Z");
    when(subscriptions.find(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub-1", TENANT, "https://old.example", List.of("*"), true, created, created)));

    banking.performSetupStep(step("pix-webhook", fields("url", URL, "enabled", "false")), NOW);

    verify(subscriptions)
        .save(
            RUN,
            ACCOUNT,
            new PixSubscription("sub-1", TENANT, URL, List.of("*"), false, created, STORED));
    verifyNoInteractions(ids);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          url | ftp://merchant.example | Autra Banking answered HTTP 400: {"errors":[{"code":"INVALID_URL","msg":"A valid HTTP or HTTPS URL is required."}]}
          eventTypes | pix_payment.received,, | Autra Banking answered HTTP 400: {"errors":[{"code":"INVALID_EVENT_TYPE","msg":"Unsupported pix-payments event type."}]}
          enabled | yes | Autra Banking answered HTTP 400: {"errors":[{"code":"BAD_REQUEST","msg":"enabled must be a boolean."}]}
          auth | BASIC | Autra Banking answered HTTP 400: {"errors":[{"code":"UNSUPPORTED_AUTH","msg":"This simulator supports only auth NONE."}]}
          extra | x | Autra Banking answered HTTP 400: {"errors":[{"code":"BAD_REQUEST","msg":"Unsupported subscription field."}]}
          """)
  void the_webhook_step_refuses_what_the_put_refuses_and_writes_nothing(
      String field, String value, String words) {
    banking();
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(true);
    SequencedMap<String, String> sent = fields("url", URL);
    sent.put(field, value);

    assertThat(banking.performSetupStep(step("pix-webhook", sent), NOW))
        .isEqualTo(new SetupStepOutcome.RefusedByTheProvider(words));
    verify(subscriptions, never()).save(any(), anyString(), any());
    verify(secrets, never()).keepTheActive(any(), anyString());
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.DISCARDED);
  }

  @Test
  void the_webhook_step_takes_auth_none_as_the_put_takes_its_auth_type() {
    banking();
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(true);

    assertThat(
            banking.performSetupStep(step("pix-webhook", fields("url", URL, "auth", "NONE")), NOW))
        .isInstanceOf(SetupStepOutcome.Performed.class);
    verify(subscriptions)
        .save(
            RUN,
            ACCOUNT,
            new PixSubscription(GENERATED, TENANT, URL, List.of("*"), true, STORED, STORED));
  }

  @Test
  void the_webhook_step_never_takes_a_secret() {
    banking();

    assertThat(
            banking.performSetupStep(
                step("pix-webhook", fields("url", URL, "secret", "s".repeat(32))), NOW))
        .isEqualTo(
            new SetupStepOutcome.RefusedByTheProvider(
                "The pix-webhook step takes url, eventTypes, enabled and auth, and never a secret: it"
                    + " keeps the signing secret already active. A different secret is set by PUT"
                    + " /v1/banking/webhooks/pix-payments through Autra's Banking API, which"
                    + " answers it once."));
    verify(subscriptions, never()).save(any(), anyString(), any());
    verifyNoInteractions(secrets);
  }

  @Test
  void the_webhook_step_with_no_active_secret_refuses_and_writes_nothing() {
    banking();
    when(secrets.keepTheActive(RUN, ACCOUNT)).thenReturn(false);

    assertThat(banking.performSetupStep(step("pix-webhook", fields("url", URL)), NOW))
        .isEqualTo(new SetupStepOutcome.RefusedByTheProvider(NO_SECRET_IS_ACTIVE));
    verify(subscriptions, never()).save(any(), anyString(), any());
    verify(secrets, never()).reuseOrReplace(any(), anyString(), any());
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.DISCARDED);
  }

  @Test
  void an_account_without_banking_is_refused_in_the_words_its_setup_read_uses() {
    for (String step : List.of("pix-key", "pix-webhook")) {
      assertThat(banking.performSetupStep(step(step, fields("url", URL)), NOW))
          .isEqualTo(new SetupStepOutcome.RefusedByTheProvider(NOT_CONFIGURED));
    }
    verifyNoInteractions(keys, subscriptions, secrets);
  }

  @Test
  void a_step_autra_does_not_have_is_answered_with_the_steps_it_has_before_any_lock() {
    assertThat(banking.performSetupStep(step("pix-keys", Map.of()), NOW))
        .isEqualTo(
            new SetupStepOutcome.NoSuchStep(
                "Autra's Pix Banking setup has no step under that key. Its steps are pix-key,"
                    + " which creates an EVP key, and pix-webhook, which subscribes to the Pix"
                    + " webhook."));
    verifyNoInteractions(accounts);
    assertThat(units.endings()).isEmpty();
  }

  @Test
  void a_step_holding_a_nul_is_one_autra_does_not_have() {
    assertThat(banking.performSetupStep(step("pix\u0000key", Map.of()), NOW))
        .isEqualTo(
            new SetupStepOutcome.NoSuchStep(
                "Autra's Pix Banking setup has no step under that key. Its steps are pix-key,"
                    + " which creates an EVP key, and pix-webhook, which subscribes to the Pix"
                    + " webhook."));
    verifyNoInteractions(accounts);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          pix-key | Autra Banking answered HTTP 400: {"errors":[{"code":"BAD_REQUEST","msg":"This simulator accepts only the type field."}]}
          pix-webhook | Autra Banking answered HTTP 400: {"errors":[{"code":"BAD_REQUEST","msg":"Unsupported subscription field."}]}
          """)
  void a_field_key_holding_a_nul_is_refused_as_a_field_the_route_does_not_take(
      String step, String words) {
    banking();

    assertThat(banking.performSetupStep(step(step, fields("t\u0000ype", "EVP")), NOW))
        .isEqualTo(new SetupStepOutcome.RefusedByTheProvider(words));
    verify(keys, never()).insertIfAbsent(any(), anyString(), any());
    verify(subscriptions, never()).save(any(), anyString(), any());
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.DISCARDED);
  }
}
