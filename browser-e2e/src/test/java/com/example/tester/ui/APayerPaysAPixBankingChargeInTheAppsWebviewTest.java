package com.example.tester.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class APayerPaysAPixBankingChargeInTheAppsWebviewTest extends AJourneyInAMobileAppsWebview {

  private static final String AUTRA = "autra";

  private static final String A_CLIENT_ID = "a-pix-banking-client";

  private static final String A_CLIENT_SECRET = "a-pix-banking-secret";

  private static final String THE_BANKING_ACCOUNT = "550e8400-e29b-41d4-a716-446655440000";

  private static final String THE_TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";

  private static final String THE_ORDER = "EMOB0000000000000000000000000123";

  private static final String THE_REFUND = "refund-order-123";

  private static final Duration THE_WEBHOOK_ARRIVES_WITHIN = Duration.ofSeconds(30);

  @Override
  String provider() {
    return AUTRA;
  }

  @BeforeEach
  void thePixBankingAccountIsConfigured() {
    setup()
        .configureAPixBankingAccount(
            testRunId(), ACCOUNT, A_CLIENT_ID, A_CLIENT_SECRET, THE_BANKING_ACCOUNT, THE_TENANT);
  }

  @Test
  @DisplayName(
      "the shop subscribes and creates a Pix Banking charge, the app's webview opens its qrCode,"
          + " the payer pays it, the shop receives pix_payment.received and reads the charge back"
          + " as COMPLETED by its id and by its txId, then refunds part of it, receives"
          + " pix_reversal.completed for its account and amount and confirms the reversal as"
          + " COMPLETED by its id")
  void aPayerPaysTheChargeTheShopCreatedThroughTheQrCodeItWasHanded() {
    String accessToken =
        shopsServer().anAutraAccessToken(testRunId(), A_CLIENT_ID, A_CLIENT_SECRET);
    String pixKey = shopsServer().anActivePixKey(testRunId(), accessToken, THE_BANKING_ACCOUNT);
    shopsServer()
        .thePixPaymentsSubscriptionAutraSaves(
            testRunId(), accessToken, merchant().whereCallbacksGo());
    String charge =
        shopsServer()
            .theImmediatePixChargeAutraCreates(
                testRunId(),
                accessToken,
                "{\"accountUuid\":\""
                    + THE_BANKING_ACCOUNT
                    + "\",\"pixKey\":\""
                    + pixKey
                    + "\",\"amount\":20.00,\"expirationSeconds\":1800,\"idempotencyKey\":\""
                    + THE_ORDER
                    + "\"}");
    assertThat(NotThroughTheBrowser.theTextFieldIn(charge, "status")).isEqualTo("ACTIVE");
    assertThat(NotThroughTheBrowser.theTextFieldIn(charge, "txId")).isEqualTo(THE_ORDER);
    String id = NotThroughTheBrowser.theTextFieldIn(charge, "id");
    String qrCode = NotThroughTheBrowser.theTextFieldIn(charge, "qrCode");

    page().navigate(qrCode);

    thePageDoesNotScrollSideways("autra's Pix Banking payer page");
    PlaywrightAssertions.assertThat(page().getByText("20.00 BRL")).isVisible();
    PlaywrightAssertions.assertThat(
            page().getByText("ACTIVE", new Page.GetByTextOptions().setExact(true)))
        .isVisible();
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Pay this Pix")).click();
    PlaywrightAssertions.assertThat(
            page().getByText("COMPLETED", new Page.GetByTextOptions().setExact(true)))
        .isVisible();

    assertThat(
            NotThroughTheBrowser.theTextFieldIn(
                shopsServer().thePixChargeAutraReads(testRunId(), accessToken, id), "status"))
        .as("the shop reads the charge the payer paid as COMPLETED by its id")
        .isEqualTo("COMPLETED");
    assertThat(
            NotThroughTheBrowser.theTextFieldIn(
                shopsServer().thePixChargeAutraReads(testRunId(), accessToken, THE_ORDER),
                "status"))
        .as("the shop reads the same charge as COMPLETED by the txId it chose")
        .isEqualTo("COMPLETED");
    String received =
        merchant()
            .theCallbackCarrying("\"txId\":\"" + THE_ORDER + "\"", THE_WEBHOOK_ARRIVES_WITHIN);
    assertThat(NotThroughTheBrowser.theTextFieldIn(received, "eventType"))
        .isEqualTo("pix_payment.received");
    assertThat(NotThroughTheBrowser.theTextFieldIn(received, "status")).isEqualTo("RECEIVED");
    assertThat(NotThroughTheBrowser.theTextFieldIn(received, "accountUuid"))
        .isEqualTo(THE_BANKING_ACCOUNT);
    assertThat(received)
        .as("the webhook carries the amount the shop charged, written as the shop wrote it")
        .contains("\"amount\":20.00,");
    String endToEnd = NotThroughTheBrowser.theTextFieldIn(received, "endToEnd");
    assertThat(endToEnd)
        .as("the shop keeps endToEnd to refund this payment later")
        .matches("E[0-9A-Z]{31}");

    String reversal =
        shopsServer()
            .thePixReversalAutraAccepts(
                testRunId(),
                accessToken,
                "{\"accountUuid\":\""
                    + THE_BANKING_ACCOUNT
                    + "\",\"originalEndToEnd\":\""
                    + endToEnd
                    + "\",\"amount\":7.50,\"reason\":\"REFUND\",\"idempotencyKey\":\""
                    + THE_REFUND
                    + "\"}");
    assertThat(NotThroughTheBrowser.theTextFieldIn(reversal, "status")).isEqualTo("ACCEPTED");
    String reversalId = NotThroughTheBrowser.theTextFieldIn(reversal, "id");
    String completed =
        merchant()
            .theCallbackCarrying(
                "\"eventType\":\"pix_reversal.completed\"", THE_WEBHOOK_ARRIVES_WITHIN);
    assertThat(NotThroughTheBrowser.theTextFieldIn(completed, "status")).isEqualTo("COMPLETED");
    assertThat(NotThroughTheBrowser.theTextFieldIn(completed, "accountUuid"))
        .as("the shop correlates the webhook by the account and the amount, as Autra advises")
        .isEqualTo(THE_BANKING_ACCOUNT);
    assertThat(completed)
        .as("the webhook carries the amount the shop refunded, written as the shop wrote it")
        .contains("\"amount\":7.50,");
    assertThat(NotThroughTheBrowser.theTextFieldIn(completed, "txId"))
        .as("the webhook names the charge the refund returns")
        .isEqualTo(THE_ORDER);
    assertThat(NotThroughTheBrowser.theTextFieldIn(completed, "endToEnd"))
        .as("the reversal has an endToEnd of its own")
        .matches("E[0-9A-Z]{31}")
        .isNotEqualTo(endToEnd);
    assertThat(completed)
        .as("Autra has not shipped reversalId and idempotencyKey in the event yet")
        .doesNotContain("reversalId")
        .doesNotContain("idempotencyKey");
    assertThat(
            NotThroughTheBrowser.theTextFieldIn(
                shopsServer().thePixReversalAutraReads(testRunId(), accessToken, reversalId),
                "status"))
        .as("the shop reads the reversal back as COMPLETED by its id")
        .isEqualTo("COMPLETED");
    theWebviewSawNothingGoWrong();
  }
}
