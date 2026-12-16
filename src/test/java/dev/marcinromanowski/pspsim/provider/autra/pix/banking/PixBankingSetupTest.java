package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.SetupFact;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.SetupRow;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.SetupStep;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.StepState;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PixBankingSetupTest {
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final PixBankingAccounts.Account ACCOUNT =
      new PixBankingAccounts.Account(
          BANK, "016a5e60-651e-471f-9dcb-5a32ad0a53c4", "12345678000190", "owner-0001", Set.of());
  private static final Instant CREATED = Instant.parse("2026-12-08T10:00:00.123456Z");
  private static final Instant UPDATED = Instant.parse("2026-12-08T10:05:00Z");
  private static final PixKey FIRST = new PixKey("key-1", BANK, CREATED);
  private static final PixKey SECOND = new PixKey("key-2", BANK, UPDATED);
  private static final String STEP_1 = "Step 1. Make sure your account has an active Pix key";
  private static final String STEP_2 = "Step 2. Subscribe to the Pix webhook";
  private static final String SUMMARY =
      "Steps 1 and 2 of Autra's Pix Banking guide for Banking account "
          + BANK
          + ", each done once, through Autra's Banking API or as a setup step this simulator"
          + " performs.";

  @Test
  void an_account_without_banking_says_banking_is_not_configured_and_has_no_step() {
    assertThat(PixBankingSetup.notConfigured("merchant"))
        .isEqualTo(
            new AccountSetup(
                "merchant",
                "Pix Banking is not configured on this account. It names no bankingAccountUuid"
                    + " and tenantId, so there is no Pix key or webhook subscription to set up.",
                List.of()));
  }

  @Test
  void an_account_with_nothing_done_lists_both_steps_to_do_and_how_each_is_done() {
    assertThat(
            PixBankingSetup.of("merchant", ACCOUNT, List.of(), null, PixBankingSecrets.Active.NONE))
        .isEqualTo(
            new AccountSetup(
                "merchant",
                SUMMARY,
                List.of(
                    new SetupStep(
                        "pix-key",
                        STEP_1,
                        StepState.TO_DO,
                        "The account has no ACTIVE key. POST /v1/banking/accounts/"
                            + BANK
                            + "/pix-keys with {\"type\":\"EVP\"} creates one.",
                        List.of()),
                    new SetupStep(
                        "pix-webhook",
                        STEP_2,
                        StepState.TO_DO,
                        "Not subscribed, so a received payment is delivered nowhere. PUT"
                            + " /v1/banking/webhooks/pix-payments subscribes. A PUT that leaves"
                            + " secret out signs with a secret it generates and answers once.",
                        List.of()))));
  }

  @Test
  void a_put_leaving_secret_out_is_said_to_sign_with_the_secret_already_active() {
    assertThat(
            PixBankingSetup.of(
                    "merchant",
                    ACCOUNT,
                    List.of(),
                    null,
                    PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET)
                .steps()
                .get(1)
                .summary())
        .endsWith(" A PUT that leaves secret out signs with the configured webhookSecret.");
    assertThat(
            PixBankingSetup.of(
                    "merchant",
                    ACCOUNT,
                    List.of(),
                    null,
                    PixBankingSecrets.Active.ONE_A_SUBSCRIPTION_SET)
                .steps()
                .get(1)
                .summary())
        .endsWith(" A PUT that leaves secret out signs with the secret a subscription set.");
  }

  @Test
  void a_done_setup_lists_every_key_and_the_subscription_without_the_secret_value() {
    PixSubscription subscription =
        new PixSubscription(
            "sub-1",
            "tenant",
            "https://merchant.example/pix",
            List.of("*"),
            true,
            CREATED,
            UPDATED);

    AccountSetup setup =
        PixBankingSetup.of(
            "merchant",
            ACCOUNT,
            List.of(FIRST, SECOND),
            subscription,
            PixBankingSecrets.Active.ONE_A_SUBSCRIPTION_SET);

    assertThat(setup.steps())
        .containsExactly(
            new SetupStep(
                "pix-key",
                STEP_1,
                StepState.DONE,
                "The account has an ACTIVE EVP key. A charge sends its value as pixKey.",
                List.of(keyRow("key-1", CREATED), keyRow("key-2", UPDATED))),
            new SetupStep(
                "pix-webhook",
                STEP_2,
                StepState.DONE,
                "Subscribed. A received payment is delivered to the url below.",
                List.of(
                    new SetupRow(
                        List.of(
                            new SetupFact("url", "https://merchant.example/pix"),
                            new SetupFact("eventTypes", "*"),
                            new SetupFact("enabled", "true"),
                            new SetupFact("createdAt", "2026-12-08T10:00:00.123456Z"),
                            new SetupFact("updatedAt", "2026-12-08T10:05:00Z"),
                            new SetupFact(
                                "signing secret", "active, set by a subscription PUT"))))));
  }

  @Test
  void the_signing_secret_row_names_where_the_secret_came_from() {
    assertThat(theSigningSecretOf(PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET))
        .isEqualTo("active, the configured webhookSecret");
    assertThat(theSigningSecretOf(PixBankingSecrets.Active.NONE))
        .isEqualTo("none, deliveries are unsigned");
  }

  @Test
  void a_subscription_that_delivers_no_received_payment_is_still_to_do_and_says_why() {
    assertThat(
            stepTwoOf(
                new PixSubscription(
                    "sub-1",
                    "tenant",
                    "https://merchant.example/pix",
                    List.of("*"),
                    false,
                    CREATED,
                    UPDATED)))
        .satisfies(
            step -> {
              assertThat(step.state()).isEqualTo(StepState.TO_DO);
              assertThat(step.summary())
                  .isEqualTo(
                      "Subscribed but disabled, so a received payment is delivered nowhere. A PUT"
                          + " with enabled true turns it on.");
              assertThat(step.rows().get(0).facts()).contains(new SetupFact("enabled", "false"));
            });
    assertThat(
            stepTwoOf(
                new PixSubscription(
                    "sub-1",
                    "tenant",
                    "https://merchant.example/pix",
                    List.of("pix_reversal.completed", "pix_payment.failed"),
                    true,
                    CREATED,
                    UPDATED)))
        .satisfies(
            step -> {
              assertThat(step.state()).isEqualTo(StepState.TO_DO);
              assertThat(step.summary())
                  .isEqualTo(
                      "Subscribed to eventTypes that leave out pix_payment.received, so a received"
                          + " payment is delivered nowhere. A PUT with eventTypes [\"*\"] includes"
                          + " it.");
              assertThat(step.rows().get(0).facts())
                  .contains(
                      new SetupFact("eventTypes", "pix_reversal.completed, pix_payment.failed"));
            });
    assertThat(
            stepTwoOf(
                    new PixSubscription(
                        "sub-1",
                        "tenant",
                        "https://merchant.example/pix",
                        List.of("pix_payment.received"),
                        true,
                        CREATED,
                        UPDATED))
                .state())
        .isEqualTo(StepState.DONE);
  }

  @Test
  void the_active_keys_are_offered_to_a_charge_in_the_order_they_were_created() {
    assertThat(PixBankingSetup.theActiveKeys(List.of(FIRST, SECOND)))
        .containsExactly(
            new AValueAFieldOffers(
                "key-1", "ACTIVE EVP key of " + BANK + ", created 2026-12-08T10:00:00.123456Z"),
            new AValueAFieldOffers(
                "key-2", "ACTIVE EVP key of " + BANK + ", created 2026-12-08T10:05:00Z"));
    assertThat(PixBankingSetup.theActiveKeys(List.of())).isEmpty();
  }

  private static SetupRow keyRow(String value, Instant createdAt) {
    return new SetupRow(
        List.of(
            new SetupFact("value", value),
            new SetupFact("type", "EVP"),
            new SetupFact("status", "ACTIVE"),
            new SetupFact("createdAt", createdAt.toString())));
  }

  private static SetupStep stepTwoOf(PixSubscription subscription) {
    return PixBankingSetup.of(
            "merchant", ACCOUNT, List.of(), subscription, PixBankingSecrets.Active.NONE)
        .steps()
        .get(1);
  }

  private static String theSigningSecretOf(PixBankingSecrets.Active secret) {
    PixSubscription subscription =
        new PixSubscription(
            "sub-1",
            "tenant",
            "https://merchant.example/pix",
            List.of("*"),
            true,
            CREATED,
            UPDATED);
    List<SetupFact> facts =
        PixBankingSetup.of("merchant", ACCOUNT, List.of(), subscription, secret)
            .steps()
            .get(1)
            .rows()
            .get(0)
            .facts();
    return facts.get(facts.size() - 1).value();
  }
}
