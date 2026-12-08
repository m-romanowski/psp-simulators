package dev.marcinromanowski.pspsim.ui;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.credentials.AccountRemovalPlan;
import dev.marcinromanowski.pspsim.kernel.credentials.ProviderAccounts;
import dev.marcinromanowski.pspsim.kernel.credentials.ProviderConfigurationPlan;
import dev.marcinromanowski.pspsim.kernel.credentials.WebhookTarget;
import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;
import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOriginationFields;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.ThePayerStep;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;

class ThePixBankingSetupPanelTest {

  private static final String A_CHARGE = "POST /v1/banking/pix/charges/immediate";

  private static final AccountSetup A_SETUP_HALF_DONE =
      new AccountSetup(
          "merchant-1",
          "Steps 1 and 2 for Banking account bank-1.",
          List.of(
              new AccountSetup.SetupStep(
                  "pix-key",
                  "Step 1. Make sure your account has an active Pix key",
                  AccountSetup.StepState.DONE,
                  "The account has an ACTIVE EVP key.",
                  List.of(
                      new AccountSetup.SetupRow(
                          List.of(
                              new AccountSetup.SetupFact("value", "key-1"),
                              new AccountSetup.SetupFact("status", "ACTIVE"))))),
              new AccountSetup.SetupStep(
                  "pix-webhook",
                  "Step 2. Subscribe to the Pix webhook",
                  AccountSetup.StepState.TO_DO,
                  "Not subscribed, so a received payment is delivered nowhere.",
                  List.of())));

  @Test
  void the_panel_draws_each_step_with_its_state_and_every_fact_of_its_rows() {
    String drawn =
        theBankingScreenOf(new ProviderModuleDouble("autra").settingUp(A_SETUP_HALF_DONE));

    assertThat(drawn)
        .contains("<h2>Pix Banking setup</h2>")
        .contains("<h3>merchant-1</h3>")
        .contains("<p>Steps 1 and 2 for Banking account bank-1.</p>")
        .contains("<h4>Step 1. Make sure your account has an active Pix key</h4>")
        .contains("<p>The account has an ACTIVE EVP key.</p>")
        .contains("<dt>State</dt><dd class=\"id\">DONE</dd>")
        .contains(
            "<dt>value</dt><dd class=\"id\">key-1</dd><dt>status</dt><dd class=\"id\">ACTIVE</dd>")
        .contains("<h4>Step 2. Subscribe to the Pix webhook</h4>")
        .contains("<dt>State</dt><dd class=\"id\">TO_DO</dd>")
        .doesNotContain("This test run configures no Autra account.");
  }

  private static final AccountSetup A_SETUP_SUBSCRIBED =
      new AccountSetup(
          "merchant-1",
          "Steps 1 and 2 for Banking account bank-1.",
          List.of(
              new AccountSetup.SetupStep(
                  "pix-key",
                  "Step 1. Make sure your account has an active Pix key",
                  AccountSetup.StepState.TO_DO,
                  "The account has no ACTIVE key.",
                  List.of()),
              new AccountSetup.SetupStep(
                  "pix-webhook",
                  "Step 2. Subscribe to the Pix webhook",
                  AccountSetup.StepState.DONE,
                  "Subscribed.",
                  List.of(
                      new AccountSetup.SetupRow(
                          List.of(
                              new AccountSetup.SetupFact("url", "https://merchant.example/pix"),
                              new AccountSetup.SetupFact(
                                  "eventTypes", "pix_payment.received, pix_reversal.completed"),
                              new AccountSetup.SetupFact(
                                  "signing secret", "active, the configured webhookSecret")))))));

  @Test
  void the_key_step_posts_the_account_and_its_key_to_the_route_a_screen_performs_a_step_on() {
    String drawn =
        theBankingScreenOf(new ProviderModuleDouble("autra").settingUp(A_SETUP_HALF_DONE))
            .replaceAll("\\s+", " ");

    assertThat(drawn)
        .contains(
            "<form class=\"form\" method=\"post\""
                + " action=\"/ui/accounts/setup?provider=autra&amp;testRunId=a-run\">"
                + " <input type=\"hidden\" name=\"accountId\" value=\"merchant-1\" />"
                + " <input type=\"hidden\" name=\"step\" value=\"pix-key\" />"
                + " <input type=\"hidden\" name=\"returnTo\" value=\"/ui/x/autra/pix-banking\" />"
                + " <div class=\"actions\"><button type=\"submit\">Create an EVP key</button></div>")
        .contains("<input type=\"hidden\" name=\"step\" value=\"pix-webhook\" />")
        .contains("<button type=\"submit\">Subscribe</button>")
        .contains("this panel does each for an account it lists")
        .doesNotContain("changes nothing.</p>");
  }

  @Test
  void the_webhook_step_is_prefilled_with_the_subscription_the_account_holds() {
    String drawn =
        theBankingScreenOf(new ProviderModuleDouble("autra").settingUp(A_SETUP_SUBSCRIBED));

    assertThat(drawn)
        .contains(
            "<input id=\"webhookUrl-merchant-1\" type=\"text\" name=\"field.url\""
                + " value=\"https://merchant.example/pix\" />")
        .contains(
            "<input id=\"webhookEventTypes-merchant-1\" type=\"text\" name=\"field.eventTypes\""
                + " placeholder=\"*\" value=\"pix_payment.received, pix_reversal.completed\" />")
        .contains("<label for=\"webhookUrl-merchant-1\">url</label>");
  }

  @Test
  void a_webhook_step_with_no_subscription_offers_empty_boxes() {
    String drawn =
        theBankingScreenOf(new ProviderModuleDouble("autra").settingUp(A_SETUP_HALF_DONE));

    assertThat(drawn)
        .contains(
            "<input id=\"webhookUrl-merchant-1\" type=\"text\" name=\"field.url\" value=\"\" />")
        .contains(
            "<input id=\"webhookEventTypes-merchant-1\" type=\"text\" name=\"field.eventTypes\""
                + " placeholder=\"*\" value=\"\" />");
  }

  @Test
  void a_refused_webhook_step_comes_back_with_what_was_typed_on_its_own_account_only() {
    Model model = new ConcurrentModel();
    model.addAttribute(
        WhatWasTyped.ATTRIBUTE,
        WhatWasTyped.theFieldsTypedFor(
            "merchant-1", "pix-webhook", Map.of("url", "ftp://typed.example", "eventTypes", "x")));

    String drawn =
        theScreenOf(
            new ProviderModuleDouble("autra").settingUp(A_SETUP_SUBSCRIBED),
            "pix-banking",
            List.of("merchant-1"),
            model);

    assertThat(drawn)
        .contains(
            "<input id=\"webhookUrl-merchant-1\" type=\"text\" name=\"field.url\""
                + " value=\"ftp://typed.example\" />")
        .contains(
            "<input id=\"webhookEventTypes-merchant-1\" type=\"text\" name=\"field.eventTypes\""
                + " placeholder=\"*\" value=\"x\" />");
  }

  @Test
  void what_was_typed_on_another_account_leaves_this_accounts_subscription_in_its_boxes() {
    Model model = new ConcurrentModel();
    model.addAttribute(
        WhatWasTyped.ATTRIBUTE,
        WhatWasTyped.theFieldsTypedFor(
            "merchant-2", "pix-webhook", Map.of("url", "ftp://typed.example")));

    String drawn =
        theScreenOf(
            new ProviderModuleDouble("autra").settingUp(A_SETUP_SUBSCRIBED),
            "pix-banking",
            List.of("merchant-1"),
            model);

    assertThat(drawn)
        .contains("value=\"https://merchant.example/pix\"")
        .doesNotContain("ftp://typed.example");
  }

  @Test
  void a_run_configuring_no_account_says_so_rather_than_drawing_an_empty_panel() {
    assertThat(theBankingScreenOf(new ProviderModuleDouble("autra"), List.of()))
        .contains("<h2>Pix Banking setup</h2>")
        .contains("<p class=\"empty\">This test run configures no Autra account.</p>")
        .doesNotContain("Autra read no one-time setup");
  }

  @Test
  void a_run_whose_accounts_have_no_setup_read_says_that_and_not_that_it_configures_none() {
    assertThat(theBankingScreenOf(new ProviderModuleDouble("autra")))
        .contains("<h2>Pix Banking setup</h2>")
        .contains(
            "<p class=\"empty\">Autra read no one-time setup for the accounts this test run"
                + " configures.</p>")
        .doesNotContain("This test run configures no Autra account.");
  }

  @Test
  void the_key_box_suggests_the_keys_this_run_produced_for_a_charge_and_nothing_else() {
    ProviderModuleDouble module =
        new ProviderModuleDouble("autra")
            .declaringTheWays(
                new ProviderOriginationFields(
                    ProviderId.of("autra"),
                    List.of(
                        new DeclaredOrigination(
                            A_CHARGE,
                            "Start a Pix Banking charge",
                            "a charge this double reports and never stores",
                            new ThePayerStep.NoPageThisSimulatorServes(
                                "this double serves no page a payer finishes."),
                            List.of(
                                AFieldATesterFillsIn.theValuesThisTestRunHasAlreadyProduced(
                                    "pixKey", "active EVP key", true, "a key this run holds."),
                                AFieldATesterFillsIn.theValuesThisTestRunHasAlreadyProduced(
                                    "otherKey", "another key", true, "another value.")))),
                    new LinkedHashMap<>()))
            .havingProduced("pixKey", new AValueAFieldOffers("key-1", "ACTIVE EVP key of bank-1"))
            .havingProduced("otherKey", new AValueAFieldOffers("other-1", "not a Pix key"));

    assertThat(theBankingScreenOf(module))
        .contains("list=\"activeKeys\"")
        .contains(
            "<option value=\"key-1\" label=\"merchant-1: ACTIVE EVP key of bank-1\"></option>")
        .doesNotContain("other-1");
  }

  @Test
  void a_screen_that_draws_no_setup_and_no_value_this_run_produced_reads_neither() {
    ProviderModuleDouble module = aModuleWithAChargeAskingForAKey().settingUp(A_SETUP_HALF_DONE);

    String drawn = theScreenOf(module, "pix-checkout", List.of("merchant-1", "merchant-2"));

    assertThat(drawn).doesNotContain("Pix Banking setup");
    assertThat(module.theSetupsItWasAskedFor()).isEmpty();
    assertThat(module.theValuesProducedItWasAskedFor()).isEmpty();
  }

  @Test
  void the_screen_that_draws_them_reads_each_account_once_however_often_it_draws_them() {
    ProviderModuleDouble module = aModuleWithAChargeAskingForAKey().settingUp(A_SETUP_HALF_DONE);

    theScreenOf(module, "pix-banking", List.of("merchant-1", "merchant-2"));

    assertThat(module.theSetupsItWasAskedFor()).containsExactly("merchant-1", "merchant-2");
    assertThat(module.theValuesProducedItWasAskedFor())
        .containsExactly("merchant-1 pixKey", "merchant-2 pixKey");
  }

  private static ProviderModuleDouble aModuleWithAChargeAskingForAKey() {
    return new ProviderModuleDouble("autra")
        .declaringTheWays(
            new ProviderOriginationFields(
                ProviderId.of("autra"),
                List.of(
                    new DeclaredOrigination(
                        A_CHARGE,
                        "Start a Pix Banking charge",
                        "a charge this double reports and never stores",
                        new ThePayerStep.NoPageThisSimulatorServes(
                            "this double serves no page a payer finishes."),
                        List.of(
                            AFieldATesterFillsIn.theValuesThisTestRunHasAlreadyProduced(
                                "pixKey", "active EVP key", true, "a key this run holds.")))),
                new LinkedHashMap<>()))
        .havingProduced("pixKey", new AValueAFieldOffers("key-1", "ACTIVE EVP key of bank-1"));
  }

  private static String theBankingScreenOf(ProviderModuleDouble module) {
    return theBankingScreenOf(module, List.of("merchant-1"));
  }

  private static String theBankingScreenOf(
      ProviderModuleDouble module, List<String> configuredAccounts) {
    return theScreenOf(module, "pix-banking", configuredAccounts);
  }

  private static String theScreenOf(
      ProviderModuleDouble module, String screen, List<String> configuredAccounts) {
    return theScreenOf(module, screen, configuredAccounts, new ConcurrentModel());
  }

  private static String theScreenOf(
      ProviderModuleDouble module, String screen, List<String> configuredAccounts, Model model) {
    ContributedScreens screens = theScreensContributed();
    String view =
        new ContributedPage(
                screens,
                new ProviderRegistry(List.of(module)),
                new ConfiguredAccounts(configuredAccounts),
                testRunId -> Instant.parse("2026-12-08T10:00:00Z"),
                "default")
            .render("autra", screen, "a-run", model);
    return ScreensThisTestDraws.drawn(view, model, screens, "autra");
  }

  private static ContributedScreens theScreensContributed() {
    return new ContributedScreens(
        List.of(
            new ContributedScreen(
                "autra", "pix-banking", "Pix", RailGroup.DAILY_WORK, 16, "Pix Banking"),
            new ContributedScreen(
                "autra", "pix-checkout", "Pix", RailGroup.DAILY_WORK, 15, "Pix Checkout")));
  }

  private record ConfiguredAccounts(List<String> identities) implements ProviderAccounts {

    @Override
    public void merge(
        ProviderId provider,
        TestRunId testRunId,
        List<String> accountIds,
        List<WebhookTarget> webhookTargets,
        ProviderConfigurationPlan plan) {
      throw new UnsupportedOperationException();
    }

    @Override
    public boolean remove(
        ProviderId provider, TestRunId testRunId, String accountId, AccountRemovalPlan plan) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<String> identitiesOf(ProviderId provider, TestRunId testRunId) {
      return identities;
    }

    @Override
    public List<WebhookTarget> webhookTargetsOf(ProviderId provider, TestRunId testRunId) {
      return List.of();
    }
  }
}
