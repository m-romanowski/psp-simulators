package com.example.tester.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ATesterSetsUpPixBankingFromItsOwnScreenTest extends AJourneyInARealBrowser {

  private static final String AUTRA = "autra";

  private static final String MERCHANT = "merchant-pix-setup";

  private static final String A_CLIENT_ID = "a-pix-setup-screen-client";

  private static final String A_CLIENT_SECRET = "a-pix-setup-screen-secret";

  private static final String THE_BANKING_ACCOUNT = "7c9e6679-7425-40de-944b-e07fc1f90ae7";

  private static final String THE_TENANT = "9b2f0c1e-3d4a-4b5c-8d6e-7f8091a2b3c4";

  private static final String THE_WEBHOOK_SECRET = "the-shop-configured-this-pix-signing-secret";

  private static final String THE_ORDER = "ESETUP0000000000000000000000000001";

  private static final String THE_SCREEN = "/ui/x/autra/pix-banking";

  private static final String THE_KEY_STEP = "Step 1. Make sure your account has an active Pix key";

  private static final String THE_WEBHOOK_STEP = "Step 2. Subscribe to the Pix webhook";

  private static final String AN_EVP_KEY =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  private static final Duration THE_WEBHOOK_ARRIVES_WITHIN = Duration.ofSeconds(30);

  @Test
  @DisplayName(
      "a tester creates an EVP key and subscribes the Pix webhook from the Pix Banking setup"
          + " panel, charges the key the screen suggests, and the receiver gets the paid charge's"
          + " pix_payment.received signed with the configured webhookSecret")
  void bothSetupStepsAreDoneFromTheScreenAndTheReceivedPaymentArrivesSigned() {
    setup()
        .configureAPixBankingAccount(
            testRunId(),
            MERCHANT,
            A_CLIENT_ID,
            A_CLIENT_SECRET,
            THE_BANKING_ACCOUNT,
            THE_TENANT,
            THE_WEBHOOK_SECRET);

    page().navigate(at(THE_SCREEN + "?testRunId=" + testRunId()));
    PlaywrightAssertions.assertThat(theStateOf(THE_KEY_STEP)).hasText("TO_DO");
    PlaywrightAssertions.assertThat(theStateOf(THE_WEBHOOK_STEP)).hasText("TO_DO");
    assertThat(theKeysTheChargeFormSuggests())
        .as("an account with no key has no active key to suggest")
        .isEmpty();

    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create an EVP key"))
        .click();

    PlaywrightAssertions.assertThat(page().locator("div.done"))
        .hasText("The provider performed setup step pix-key for account " + MERCHANT + ".");
    theBrowserLandsOn(
        theScreenWith(THE_SCREEN, "provider", AUTRA),
        "a setup step comes back to the screen it was performed from");
    PlaywrightAssertions.assertThat(theStateOf(THE_KEY_STEP)).hasText("DONE");
    PlaywrightAssertions.assertThat(theFactOf(THE_KEY_STEP, "status")).hasText("ACTIVE");
    String theKey = theFactOf(THE_KEY_STEP, "value").innerText();
    assertThat(theKey).as("step 1 shows the EVP key it created").matches(AN_EVP_KEY);
    PlaywrightAssertions.assertThat(theStateOf(THE_WEBHOOK_STEP)).hasText("TO_DO");

    exactly("url").fill(merchant().whereCallbacksGo());
    PlaywrightAssertions.assertThat(exactly("eventTypes")).hasValue("");
    page()
        .getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Subscribe").setExact(true))
        .click();

    PlaywrightAssertions.assertThat(page().locator("div.done"))
        .hasText("The provider performed setup step pix-webhook for account " + MERCHANT + ".");
    PlaywrightAssertions.assertThat(theStateOf(THE_WEBHOOK_STEP)).hasText("DONE");
    PlaywrightAssertions.assertThat(theFactOf(THE_WEBHOOK_STEP, "url"))
        .hasText(merchant().whereCallbacksGo());
    PlaywrightAssertions.assertThat(theFactOf(THE_WEBHOOK_STEP, "eventTypes")).hasText("*");
    PlaywrightAssertions.assertThat(theFactOf(THE_WEBHOOK_STEP, "signing secret"))
        .hasText("active, the configured webhookSecret");
    PlaywrightAssertions.assertThat(theStateOf(THE_KEY_STEP)).hasText("DONE");
    theSecretIsNowhereOnThePage();

    List<Map<String, String>> suggested = theKeysTheChargeFormSuggests();
    assertThat(suggested)
        .as("the charge form suggests the one key step 1 created, labelled with its account")
        .singleElement()
        .satisfies(
            key -> {
              assertThat(key.get("value")).isEqualTo(theKey);
              assertThat(key.get("label")).startsWith(MERCHANT + ": ");
            });
    exactly("Active EVP key").fill(suggested.get(0).get("value"));
    exactly("Amount in BRL").fill("20.00");
    exactly("Idempotency key").fill(THE_ORDER);
    page()
        .getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start a Pix Banking charge"))
        .click();
    PlaywrightAssertions.assertThat(page().locator("div.done"))
        .containsText("The provider answered this start");
    theSecretIsNowhereOnThePage();

    String accessToken =
        outsideTheBrowser().anAutraAccessToken(testRunId(), A_CLIENT_ID, A_CLIENT_SECRET);
    page()
        .navigate(
            NotThroughTheBrowser.theTextFieldIn(
                outsideTheBrowser().thePixChargeAutraReads(testRunId(), accessToken, THE_ORDER),
                "qrCode"));
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Pay this Pix")).click();
    PlaywrightAssertions.assertThat(
            page().getByText("COMPLETED", new Page.GetByTextOptions().setExact(true)))
        .isVisible();
    theSecretIsNowhereOnThePage();

    TheMerchant.ACallback received =
        merchant()
            .theCallbackAsSentCarrying(
                "\"txId\":\"" + THE_ORDER + "\"", THE_WEBHOOK_ARRIVES_WITHIN);
    String body = new String(received.body(), StandardCharsets.UTF_8);
    assertThat(NotThroughTheBrowser.theTextFieldIn(body, "eventType"))
        .isEqualTo("pix_payment.received");
    assertThat(NotThroughTheBrowser.theTextFieldIn(body, "accountUuid"))
        .isEqualTo(THE_BANKING_ACCOUNT);
    assertThat(received.header("X-Autra-Signature"))
        .as("the delivery the panel's subscription received is signed with the configured secret")
        .contains("sha256=" + hmacSha256(THE_WEBHOOK_SECRET, received.body()));

    theBrowserSawNothingGoWrong();
  }

  @Test
  @DisplayName(
      "Subscribe on an account with no webhookSecret is refused in words that send the tester to"
          + " the Configuration screen, and step 2 stays TO_DO")
  void subscribingWithNoSecretToKeepIsRefusedAndChangesNothing() {
    setup()
        .configureAPixBankingAccount(
            testRunId(), MERCHANT, A_CLIENT_ID, A_CLIENT_SECRET, THE_BANKING_ACCOUNT, THE_TENANT);

    page().navigate(at(THE_SCREEN + "?testRunId=" + testRunId()));
    PlaywrightAssertions.assertThat(theStateOf(THE_WEBHOOK_STEP)).hasText("TO_DO");

    exactly("url").fill(merchant().whereCallbacksGo());
    page()
        .getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Subscribe").setExact(true))
        .click();

    PlaywrightAssertions.assertThat(page().locator("div.refusal"))
        .containsText("No signing secret is active for this account");
    theBrowserLandsOn(
        theScreenWith(THE_SCREEN, "provider", AUTRA),
        "a refused setup step is answered on the screen it was asked from");
    assertThat(page().innerText("div.refusal"))
        .as("the refusal names where a tester sets the secret this step will not generate")
        .contains("Set webhookSecret on the account on the Configuration screen");
    PlaywrightAssertions.assertThat(theStateOf(THE_WEBHOOK_STEP)).hasText("TO_DO");
    assertThat(theFactsOf(THE_WEBHOOK_STEP).count())
        .as("a refused subscription writes nothing, so step 2 lists no subscription")
        .isZero();
    PlaywrightAssertions.assertThat(exactly("url")).hasValue(merchant().whereCallbacksGo());

    theBrowserSawNothingGoWrong();
  }

  @AfterEach
  void forgetTheRunAndItsAccountWhetherOrNotTheJourneyPassed() {
    setup().forgetTheTestRunAndItsAccount(AUTRA, testRunId(), MERCHANT);
  }

  private void theSecretIsNowhereOnThePage() {
    assertThat(page().url())
        .as("the address a step lands on never carries the signing secret")
        .doesNotContain(THE_WEBHOOK_SECRET);
    assertThat(page().content())
        .as("the panel says where the signing secret came from and never what it is")
        .doesNotContain(THE_WEBHOOK_SECRET);
  }

  private Locator exactly(String label) {
    return page().getByLabel(label, new Page.GetByLabelOptions().setExact(true));
  }

  private Locator theStep(String title) {
    return page()
        .locator(
            "xpath=//section[h2[normalize-space()='Pix Banking setup']]"
                + "//div[h4[normalize-space()='"
                + title
                + "']]");
  }

  private Locator theStateOf(String title) {
    return theStep(title)
        .locator("xpath=./dl/dt[normalize-space()='State']/following-sibling::dd[1]");
  }

  private Locator theFactOf(String title, String named) {
    return theStep(title)
        .locator("xpath=./dl/dt[normalize-space()='" + named + "']/following-sibling::dd[1]");
  }

  private Locator theFactsOf(String title) {
    return theStep(title).locator("xpath=./dl/dt[normalize-space()!='State']");
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, String>> theKeysTheChargeFormSuggests() {
    return (List<Map<String, String>>)
        exactly("Active EVP key")
            .evaluate(
                "box => [...box.list.options].map((option) =>"
                    + " ({value: option.value, label: option.label}))");
  }

  private static String hmacSha256(String secret, byte[] body) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(body));
    } catch (GeneralSecurityException unavailable) {
      throw new IllegalStateException("HmacSHA256 is unavailable", unavailable);
    }
  }
}
