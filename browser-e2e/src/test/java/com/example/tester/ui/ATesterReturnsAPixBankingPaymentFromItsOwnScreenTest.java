package com.example.tester.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ATesterReturnsAPixBankingPaymentFromItsOwnScreenTest extends AJourneyInARealBrowser {

  private static final String AUTRA = "autra";

  private static final String MERCHANT = "merchant-pix-banking";

  private static final String A_CLIENT_ID = "a-pix-banking-screen-client";

  private static final String A_CLIENT_SECRET = "a-pix-banking-screen-secret";

  private static final String THE_BANKING_ACCOUNT = "550e8400-e29b-41d4-a716-446655440000";

  private static final String THE_TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";

  private static final String THE_ORDER = "ESCREEN00000000000000000000000001";

  private static final String THE_SCREEN = "/ui/x/autra/pix-banking";

  private static final Pattern AN_END_TO_END = Pattern.compile("E[0-9A-Z]{31}");

  @Test
  @DisplayName(
      "a tester pays a charge, returns part of it from the Pix Banking screen, sees the reversal"
          + " listed and the balance go down, and sees a held reversal complete once the clock"
          + " moves")
  void aReceivedPaymentIsReturnedFromTheScreenThatShowsTheBalance() {
    setup()
        .configureAPixBankingAccountOnAPinnedClock(
            testRunId(),
            MERCHANT,
            A_CLIENT_ID,
            A_CLIENT_SECRET,
            THE_BANKING_ACCOUNT,
            THE_TENANT,
            "2026-12-04T10:00:00Z");
    String accessToken =
        outsideTheBrowser().anAutraAccessToken(testRunId(), A_CLIENT_ID, A_CLIENT_SECRET);
    String pixKey =
        outsideTheBrowser().anActivePixKey(testRunId(), accessToken, THE_BANKING_ACCOUNT);

    page().navigate(at(THE_SCREEN + "?testRunId=" + testRunId()));
    PlaywrightAssertions.assertThat(
            page().getByText("This test run holds no Pix Banking reversal."))
        .isVisible();
    exactly("Active EVP key").fill(pixKey);
    exactly("Amount in BRL").fill("20.00");
    exactly("Idempotency key").fill(THE_ORDER);
    page()
        .getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start a Pix Banking charge"))
        .click();
    theScreenAnswers("The provider answered this start");

    page()
        .navigate(
            NotThroughTheBrowser.theTextFieldIn(
                outsideTheBrowser().thePixChargeAutraReads(testRunId(), accessToken, THE_ORDER),
                "qrCode"));
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Pay this Pix")).click();
    PlaywrightAssertions.assertThat(
            page().getByText("COMPLETED", new Page.GetByTextOptions().setExact(true)))
        .isVisible();

    page().navigate(at(THE_SCREEN + "?testRunId=" + testRunId()));
    assertThat(theBalanceOnTheScreen()).isEqualByComparingTo("20.00");
    String endToEnd = theEndToEndThePaidChargePrints();

    exactly("endToEnd of the received payment").fill(endToEnd);
    exactly("Amount to return in BRL").fill("99.00");
    exactly("Reason").fill("REFUND");
    exactly("Reversal idempotency key").fill("screen-refund-0");
    startAReversal();

    PlaywrightAssertions.assertThat(page().locator("div.refusal")).isVisible();
    PlaywrightAssertions.assertThat(page()).hasURL(theScreenRedirectedToWith("provider=" + AUTRA));
    assertThat(page().innerText("div.refusal"))
        .as("a rejected reversal names Autra's own code and message on the screen it came from")
        .contains("REVERSAL_REJECTED")
        .contains("The reversals of the original Pix would exceed its amount.");
    PlaywrightAssertions.assertThat(theFactIn(theReversalRowOf("screen-refund-0"), "Status"))
        .hasText("FAILED");
    PlaywrightAssertions.assertThat(exactly("Amount to return in BRL")).hasValue("99.00");
    PlaywrightAssertions.assertThat(exactly("Reversal idempotency key")).hasValue("");
    PlaywrightAssertions.assertThat(exactly("Amount in BRL")).hasValue("");

    exactly("Amount to return in BRL").fill("7.50");
    exactly("Reversal idempotency key").fill("screen-refund-1");
    startAReversal();

    theScreenAnswers("The provider answered this start");
    PlaywrightAssertions.assertThat(page()).hasURL(theScreenRedirectedToWith("started=[^&]+"));
    Locator first = theReversalRowOf("screen-refund-1");
    PlaywrightAssertions.assertThat(theFactIn(first, "Status")).hasText("COMPLETED");
    PlaywrightAssertions.assertThat(theFactIn(first, "Reason")).hasText("REFUND");
    PlaywrightAssertions.assertThat(theFactIn(first, "Original endToEnd")).hasText(endToEnd);
    PlaywrightAssertions.assertThat(theFactIn(first, "Original businessKey")).hasText(THE_ORDER);
    PlaywrightAssertions.assertThat(theFactIn(first, "Amount")).hasText("7.50 BRL");
    assertThat(theBalanceOnTheScreen())
        .as("the reversal is debited from the balance the screen shows")
        .isEqualByComparingTo("12.50");

    setup().holdEveryPixBankingReversalAccepted(testRunId(), MERCHANT, 60_000);
    exactly("endToEnd of the received payment").fill(endToEnd);
    exactly("Amount to return in BRL").fill("2.50");
    exactly("Reason").fill("MED_OPERATIONAL");
    exactly("Reversal idempotency key").fill("screen-refund-2");
    startAReversal();

    Locator held = theReversalRowOf("screen-refund-2");
    PlaywrightAssertions.assertThat(theFactIn(held, "Status")).hasText("ACCEPTED");
    assertThat(theBalanceOnTheScreen()).isEqualByComparingTo("10.00");
    assertThat(theBusinessKeysInTheirOrder())
        .as("the reversals are listed newest first")
        .startsWith("screen-refund-2", "screen-refund-1");

    setup().advanceTheClock(AUTRA, testRunId(), "PT1M");
    page().reload();

    PlaywrightAssertions.assertThat(theFactIn(theReversalRowOf("screen-refund-2"), "Status"))
        .hasText("COMPLETED");
    assertThat(theBalanceOnTheScreen()).isEqualByComparingTo("10.00");
    assertThat(
            NotThroughTheBrowser.theTextFieldIn(
                outsideTheBrowser()
                    .thePixReversalAutraReads(
                        testRunId(),
                        accessToken,
                        theFactIn(theReversalRowOf("screen-refund-2"), "Reversal ID").innerText()),
                "status"))
        .as("the provider API reads the reversal the screen started as the screen lists it")
        .isEqualTo("COMPLETED");

    page().setViewportSize(TheBrowser.A_PHONE_IS_THIS_WIDE, TheBrowser.A_PHONE_IS_THIS_TALL);
    assertThat(browser().howWideTheDocumentIs())
        .as("the Pix Banking screen must not push the page sideways on a phone")
        .isLessThanOrEqualTo(browser().howWideTheViewportIs());
    theBrowserSawNothingGoWrong();
    setup().forgetTheTestRunAndItsAccount(AUTRA, testRunId(), MERCHANT);
  }

  private Locator exactly(String label) {
    return page().getByLabel(label, new Page.GetByLabelOptions().setExact(true));
  }

  private void theScreenAnswers(String answer) {
    PlaywrightAssertions.assertThat(page().locator("div.done")).containsText(answer);
  }

  private static Pattern theScreenRedirectedToWith(String parameter) {
    return Pattern.compile("^[^?]*" + THE_SCREEN + "\\?(?:[^#]*&)?" + parameter + "(?:&.*)?$");
  }

  private void startAReversal() {
    page()
        .getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start a Pix Banking reversal"))
        .click();
  }

  private String theEndToEndThePaidChargePrints() {
    Matcher found =
        AN_END_TO_END.matcher(page().locator("dt:text-is('endToEnd') + dd").first().innerText());
    assertThat(found.find()).as("the paid charge's row prints its endToEnd").isTrue();
    return found.group();
  }

  private BigDecimal theBalanceOnTheScreen() {
    String balances =
        page()
            .locator("section.panel", new Page.LocatorOptions().setHasText("Banking balances"))
            .innerText();
    Matcher shown =
        Pattern.compile(Pattern.quote(THE_BANKING_ACCOUNT) + ",\\s*([0-9.]+)\\s*BRL")
            .matcher(balances);
    assertThat(shown.find()).as("a balance in " + balances).isTrue();
    return new BigDecimal(shown.group(1));
  }

  private Locator theReversals() {
    return page()
        .locator(
            "xpath=//section[h2[normalize-space()='Pix Banking reversals']]/div[@class='body']");
  }

  private Locator theReversalRowOf(String businessKey) {
    return theReversals().locator("xpath=./div[dl/dd[normalize-space()='" + businessKey + "']]");
  }

  private List<String> theBusinessKeysInTheirOrder() {
    return theReversals()
        .locator("xpath=./div/dl/dt[.='businessKey']/following-sibling::dd[1]")
        .allInnerTexts();
  }

  private static Locator theFactIn(Locator row, String named) {
    return row.locator("xpath=./dl/dt[normalize-space()='" + named + "']/following-sibling::dd[1]");
  }
}
