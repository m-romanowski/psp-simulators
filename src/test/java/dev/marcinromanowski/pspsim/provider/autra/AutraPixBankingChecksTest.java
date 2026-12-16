package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.smoke.CannedTransport;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckJson;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckRequest;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckResponse;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckTransport;
import dev.marcinromanowski.pspsim.kernel.smoke.ContractCheck;
import dev.marcinromanowski.pspsim.kernel.smoke.CountingIds;
import dev.marcinromanowski.pspsim.kernel.smoke.FailureKind;
import dev.marcinromanowski.pspsim.kernel.smoke.MalformedVendorSampleException;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeRun;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeRunner;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeVerdict;
import dev.marcinromanowski.pspsim.kernel.smoke.VendorSamples;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AutraPixBankingChecksTest {

  private static final String TOKEN = "/v1/oauth/token";

  private static final String KEYS =
      "/v1/banking/accounts/550e8400-e29b-41d4-a716-446655440000/pix-keys";

  private static final String SUBSCRIPTION = "/v1/banking/webhooks/pix-payments";

  private static final String CHARGES = "/v1/banking/pix/charges/immediate";

  private static final String THE_CHARGE = "/v1/banking/pix/charges/chg-1";

  private static final String THE_PAGE = "/autra/pix-banking/pay";

  private static final String THE_PAGE_THE_QR_OPENS =
      "/autra/pix-banking/pay?testRunId=smoke&charge=c-1";

  private static final String REVERSALS = "/v1/banking/pix/reversals";

  private static final String THE_REVERSAL = "/v1/banking/pix/reversals/rev-1";

  private static final String WEBHOOKS = "/__simulator/autra/webhooks";

  private static final String RESET = "/__simulator/autra/reset";

  private static final String CONFIG = "/__simulator/autra/config";

  private static final String ADVANCE = "/__simulator/autra/clock/advance";

  private static final String THE_BEARER = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9";

  private static final String A_TOKEN_WAS_MINTED =
      "{\"accessToken\":\"" + THE_BEARER + "\",\"tokenType\":\"Bearer\",\"expiresIn\":3600}";

  private static final String THE_SECRET_THE_FIRST_CHECK_CONFIGURES =
      "smoke-webhook-secret-000000000000000000000003";

  private static final String A_KEY_WAS_CREATED =
      "{\"type\":\"EVP\",\"value\":\"k-1\",\"status\":\"ACTIVE\"}";

  private static final String THE_KEY_IS_LISTED =
      "{\"items\":[{\"type\":\"EVP\",\"value\":\"k-1\",\"status\":\"ACTIVE\"}]}";

  private static final String A_CHARGE_WAS_CREATED =
      "{\"id\":\"chg-1\",\"status\":\"ACTIVE\",\"txId\":\"EMOB0000000000000000000000000123\","
          + "\"qrCode\":\"http://localhost:8080"
          + THE_PAGE_THE_QR_OPENS
          + "\"}";

  private static final String THE_PAGE_OFFERS_A_PAYMENT =
      "<!doctype html><form method=\"post\" action=\"/autra/pix-banking/pay?testRunId=smoke&amp;"
          + "charge=c-1\"><button type=\"submit\">Pay this Pix</button></form>";

  private static final String THE_PAYMENT_WAS_DELIVERED =
      "[{\"payload\":{\"eventType\":[\"pix_payment.received\"],\"status\":[\"RECEIVED\"],"
          + "\"amount\":[\"20.00\"],\"operationData.txId\":[\"EMOB0000000000000000000000000123\"],"
          + "\"operationData.entryMode\":[\"QR_CODE_DYNAMIC\"],\"endToEnd\":[\"E2E-1\"]},"
          + "\"attempts\":[{\"sentHeaders\":{\"X-Autra-Signature\":[\"sha256=3b1f\"]}}]}]";

  private static final String THE_REFUND_WAS_DELIVERED_BESIDE_THE_PAYMENT =
      "[{\"payload\":{\"eventType\":[\"pix_payment.received\"],\"status\":[\"RECEIVED\"],"
          + "\"accountUuid\":[\"550e8400-e29b-41d4-a716-446655440000\"],\"amount\":[\"20.00\"]}},"
          + "{\"payload\":{\"eventType\":[\"a decoy\"],\"status\":[\"COMPLETED\"],"
          + "\"accountUuid\":[\"another-account\"],\"amount\":[\"10.50\"]}},"
          + "{\"providerObjectId\":\"pix-banking:reversal:bWVyY2hhbnQtMQ:NTUwZTg0MDAtZTI5Yi00MWQ0LWE3MTYtNDQ2NjU1NDQwMDAw:cmV2LTE\","
          + "\"payload\":{\"eventType\":[\"pix_reversal.completed\"],\"status\":[\"COMPLETED\"],"
          + "\"accountUuid\":[\"550e8400-e29b-41d4-a716-446655440000\"],\"amount\":[\"10.50\"]}}]";

  private final List<ContractCheck> checks =
      new AutraPixBankingChecks(new CheckJson(), new CountingIds(), VendorSamples.of("autra"))
          .all();

  private final SmokeRunner runner = new SmokeRunner(Instant::now, provider -> List.of());

  @Test
  void pix_banking_publishes_a_check_for_each_step_of_the_guide_that_a_client_can_observe() {
    assertThat(checks)
        .extracting(ContractCheck::operation)
        .containsExactly(
            "POST /v1/banking/accounts/{accountId}/pix-keys",
            "POST /v1/banking/pix/charges/immediate paid through its qrCode",
            "POST /v1/banking/pix/reversals",
            "POST /v1/banking/pix/reversals 91 days after the payment");
  }

  @Test
  void the_key_check_credits_the_banking_references_create_example_and_the_guide_its_secret() {
    assertThat(creditedBy(checks.get(0)))
        .containsExactly(
            "type from autra/pix-key-active, published example, https://autra.readme.io/reference/banking",
            "status from autra/pix-key-active, published example, https://autra.readme.io/reference/banking",
            "listed.status from autra/pix-key-active, published example, "
                + "https://autra.readme.io/reference/banking");
    assertThat(creditedBy(checks.get(1)).get(0))
        .isEqualTo(
            "subscription.secret from autra/pix-subscription-secret, published rule, "
                + "the Pix Banking guide supplied by Autra, step 2, and "
                + "https://autra.readme.io/reference/put_v1-banking-webhooks-domain");
    assertThat(creditedBy(checks.get(2)))
        .containsExactly(
            "reversal.status from autra/pix-reversal-completed, published example, Autra's answer"
                + " to the Pix Banking reversal questions, and"
                + " https://autra.readme.io/reference/get_v1-banking-pix-reversals-id",
            "webhook.eventType from autra/pix-reversal-completed, published example, Autra's"
                + " answer to the Pix Banking reversal questions, and"
                + " https://autra.readme.io/reference/get_v1-banking-pix-reversals-id",
            "webhook.status from autra/pix-reversal-completed, published example, Autra's answer"
                + " to the Pix Banking reversal questions, and"
                + " https://autra.readme.io/reference/get_v1-banking-pix-reversals-id");
  }

  @Test
  void every_value_a_pix_banking_check_expects_is_the_one_the_guide_publishes() {
    assertThat(expectedBy(checks.get(0)))
        .containsExactly("type=EVP", "status=ACTIVE", "listed.status=ACTIVE");
    assertThat(expectedBy(checks.get(1)))
        .containsExactly(
            "subscription.secret=the acquiring webhook secret",
            "charge.status=ACTIVE",
            "charge.txId=EMOB0000000000000000000000000123",
            "paid.status=COMPLETED",
            "webhook.eventType=pix_payment.received",
            "webhook.status=RECEIVED",
            "webhook.amount=20.00",
            "webhook.operationData.txId=EMOB0000000000000000000000000123",
            "webhook.operationData.entryMode=QR_CODE_DYNAMIC",
            "webhook.signature.prefix=sha256=");
    assertThat(expectedBy(checks.get(2)))
        .containsExactly(
            "reversal.status=COMPLETED",
            "webhook.eventType=pix_reversal.completed",
            "webhook.status=COMPLETED");
    assertThat(expectedBy(checks.get(3)))
        .containsExactly("httpStatus=409", "errors.code=REFUND_WINDOW_EXPIRED");
  }

  @Test
  void the_key_check_holds_when_the_created_key_is_an_active_evp_and_is_listed_active() {
    CannedTransport transport =
        keys().answeringInTurn("GET", KEYS, ok("{\"items\":[]}"), ok(THE_KEY_IS_LISTED));

    assertThat(runner.run(List.of(checks.get(0)), transport).verdicts())
        .singleElement()
        .isInstanceOf(SmokeVerdict.Passed.class);
    assertThat(theRoutesSent(transport))
        .containsSubsequence("GET " + KEYS, "POST " + KEYS, "GET " + KEYS);
  }

  @Test
  void the_key_check_fails_naming_the_listing_when_the_created_key_is_listed_otherwise() {
    CannedTransport transport =
        keys()
            .answeringInTurn(
                "GET",
                KEYS,
                ok("{\"items\":[]}"),
                ok(THE_KEY_IS_LISTED.replace("ACTIVE", "INACTIVE")));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(0)), transport));
    assertThat(failed.field()).isEqualTo("listed.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_AS_PUBLISHED);
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-key-active");
  }

  @Test
  void the_key_check_reads_the_listing_of_the_key_it_created_wherever_it_is_listed() {
    CannedTransport transport =
        keys()
            .answeringInTurn(
                "GET",
                KEYS,
                ok("{\"items\":[]}"),
                ok(
                    "{\"items\":[{\"type\":\"EVP\",\"value\":\"k-0\",\"status\":\"PENDING\"},"
                        + "{\"type\":\"EVP\",\"value\":\"k-1\",\"status\":\"ACTIVE\"}]}"));

    assertThat(runner.run(List.of(checks.get(0)), transport).verdicts())
        .singleElement()
        .isInstanceOf(SmokeVerdict.Passed.class);
  }

  @Test
  void the_key_check_fails_when_another_key_is_listed_active_beside_the_one_it_created() {
    CannedTransport transport =
        keys()
            .answeringInTurn(
                "GET",
                KEYS,
                ok("{\"items\":[]}"),
                ok(
                    "{\"items\":[{\"type\":\"EVP\",\"value\":\"k-0\",\"status\":\"ACTIVE\"},"
                        + "{\"type\":\"EVP\",\"value\":\"k-1\",\"status\":\"PENDING\"}]}"));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(0)), transport));
    assertThat(failed.field()).isEqualTo("listed.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_AS_PUBLISHED);
  }

  @Test
  void the_key_check_fails_naming_the_listing_when_the_key_it_created_is_not_listed() {
    CannedTransport transport =
        keys()
            .answeringInTurn(
                "GET", KEYS, ok("{\"items\":[]}"), ok(THE_KEY_IS_LISTED.replace("k-1", "k-0")));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(0)), transport));
    assertThat(failed.field()).isEqualTo("listed.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void the_key_check_fails_naming_the_status_when_the_created_key_is_not_active() {
    CannedTransport transport =
        prepared()
            .answering("GET", KEYS, 200, THE_KEY_IS_LISTED)
            .answering("POST", KEYS, 200, A_KEY_WAS_CREATED.replace("ACTIVE", "PENDING"));

    assertThat(theFailure(runner.run(List.of(checks.get(0)), transport)).field())
        .isEqualTo("status");
  }

  @Test
  void the_paid_charge_check_holds_when_every_step_answers_as_the_guide_publishes() {
    assertThat(runner.run(List.of(checks.get(1)), aPaidCharge()).verdicts())
        .singleElement()
        .isInstanceOf(SmokeVerdict.Passed.class);
  }

  @Test
  void the_payer_opens_the_qr_code_on_this_simulator_and_posts_the_form_the_page_offers() {
    CannedTransport transport = aPaidCharge();

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport))
        .containsSubsequence(
            "POST " + CHARGES,
            "GET " + THE_PAGE_THE_QR_OPENS,
            "POST " + THE_PAGE_THE_QR_OPENS,
            "GET " + THE_CHARGE,
            "GET " + WEBHOOKS);
    assertThat(theSent(transport, "POST", THE_PAGE).body()).isEmpty();
  }

  @Test
  void a_qr_code_without_a_query_is_opened_at_its_path_alone() {
    CannedTransport transport =
        aPaidCharge()
            .answering(
                "POST",
                CHARGES,
                200,
                A_CHARGE_WAS_CREATED.replace(THE_PAGE_THE_QR_OPENS, "/autra/pix-banking/pay"));

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).contains("GET /autra/pix-banking/pay");
  }

  @Test
  void a_page_that_offers_no_form_is_left_without_a_payment() {
    CannedTransport transport =
        aPaidCharge().answering("GET", THE_PAGE, 200, "<!doctype html><dl></dl>");

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + THE_PAGE_THE_QR_OPENS);
  }

  @Test
  void the_charge_carries_the_key_it_created_and_the_guides_amount_expiry_and_order() {
    CannedTransport transport = aPaidCharge();

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theSent(transport, "POST", CHARGES).body())
        .isEqualTo(
            "{\"accountUuid\":\"550e8400-e29b-41d4-a716-446655440000\",\"pixKey\":\"k-1\","
                + "\"amount\":20.00,\"expirationSeconds\":1800,"
                + "\"idempotencyKey\":\"EMOB0000000000000000000000000123\"}");
    assertThat(theSent(transport, "PUT", SUBSCRIPTION).body())
        .isEqualTo("{\"url\":\"http://127.0.0.1:1/smoke\",\"eventTypes\":[\"*\"]}");
    assertThat(theSent(transport, "POST", CHARGES).headers())
        .containsEntry("Authorization", "Bearer " + THE_BEARER);
  }

  @Test
  void an_active_key_the_account_already_lists_is_charged_without_creating_another() {
    CannedTransport transport =
        aPaidCharge()
            .answering(
                "GET",
                KEYS,
                200,
                "{\"items\":[{\"value\":\"k-0\",\"status\":\"INACTIVE\"},"
                    + "{\"value\":\"k-2\",\"status\":\"ACTIVE\"}]}");

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + KEYS);
    assertThat(theSent(transport, "POST", CHARGES).body()).contains("\"pixKey\":\"k-2\"");
  }

  @Test
  void a_key_listing_that_names_no_items_leads_to_a_created_key() {
    CannedTransport transport = aPaidCharge().answering("GET", KEYS, 200, "[]");

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).contains("POST " + KEYS);
    assertThat(theSent(transport, "POST", CHARGES).body()).contains("\"pixKey\":\"k-1\"");
  }

  @Test
  void a_key_listing_whose_items_are_not_a_list_leads_to_a_created_key() {
    CannedTransport transport = aPaidCharge().answering("GET", KEYS, 200, "{\"items\":{}}");

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).contains("POST " + KEYS);
  }

  @Test
  void no_charge_is_created_when_no_key_could_be_had_and_the_charge_is_not_observed() {
    CannedTransport transport = aPaidCharge().answering("POST", KEYS, 200, "{}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + CHARGES);
    assertThat(failed.field()).isEqualTo("charge.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void a_charge_answered_without_a_qr_code_is_never_paid() {
    CannedTransport transport =
        aPaidCharge().answering("POST", CHARGES, 200, "{\"id\":\"chg-1\",\"status\":\"ACTIVE\"}");

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).noneMatch(route -> route.contains(THE_PAGE));
    assertThat(theRoutesSent(transport)).doesNotContain("GET " + THE_CHARGE);
  }

  @Test
  void a_charge_answered_without_an_id_is_never_paid() {
    CannedTransport transport =
        aPaidCharge()
            .answering("POST", CHARGES, 200, A_CHARGE_WAS_CREATED.replace("\"id\":\"chg-1\",", ""));

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theRoutesSent(transport)).noneMatch(route -> route.contains(THE_PAGE));
  }

  @Test
  void the_paid_charge_check_fails_naming_the_secret_when_the_subscription_signs_with_another() {
    CannedTransport transport =
        aPaidCharge().answering("PUT", SUBSCRIPTION, 200, "{\"secret\":\"a-secret-of-its-own\"}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));
    assertThat(failed.field()).isEqualTo("subscription.secret");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_AS_PUBLISHED);
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-subscription-secret");
  }

  @Test
  void the_paid_charge_check_fails_naming_the_secret_when_the_subscription_answers_none() {
    CannedTransport transport = aPaidCharge().answering("PUT", SUBSCRIPTION, 200, "{}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));
    assertThat(failed.field()).isEqualTo("subscription.secret");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void the_paid_charge_check_fails_naming_the_read_back_when_the_charge_stays_active() {
    CannedTransport transport =
        aPaidCharge().answering("GET", THE_CHARGE, 200, "{\"status\":\"ACTIVE\"}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));
    assertThat(failed.field()).isEqualTo("paid.status");
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-charge-status");
  }

  @Test
  void the_paid_charge_check_fails_naming_the_entry_mode_when_the_event_names_another() {
    CannedTransport transport =
        aPaidCharge()
            .answering(
                "GET",
                WEBHOOKS,
                200,
                THE_PAYMENT_WAS_DELIVERED.replace("QR_CODE_DYNAMIC", "QR_CODE_STATIC"));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));
    assertThat(failed.field()).isEqualTo("webhook.operationData.entryMode");
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-payment-received");
  }

  @Test
  void the_paid_charge_check_fails_naming_the_signature_when_the_delivery_names_no_algorithm() {
    CannedTransport transport =
        aPaidCharge()
            .answering(
                "GET", WEBHOOKS, 200, THE_PAYMENT_WAS_DELIVERED.replace("sha256=3b1f", "3b1f"));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));
    assertThat(failed.field()).isEqualTo("webhook.signature.prefix");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-payments-webhook-signature");
  }

  @Test
  void every_check_resets_its_run_and_returns_its_clock_to_the_host_once_it_is_done() {
    CannedTransport transport = aPaidCharge();

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theLastTwoSent(transport))
        .containsExactly(
            "POST " + RESET + " {\"scope\":\"TEST_RUN\"}", "PUT " + CONFIG + " {\"clock\":{}}");
  }

  @Test
  void a_check_that_could_not_read_an_answer_still_leaves_nothing_behind() {
    CannedTransport transport = aPaidCharge().answering("GET", KEYS, 200, "<html>");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(1)), transport));

    assertThat(failed.kind()).isEqualTo(FailureKind.UNREACHABLE);
    assertThat(theLastTwoSent(transport))
        .containsExactly(
            "POST " + RESET + " {\"scope\":\"TEST_RUN\"}", "PUT " + CONFIG + " {\"clock\":{}}");
  }

  @Test
  void a_reset_that_fails_once_the_check_is_done_still_returns_its_clock_to_the_host() {
    CannedTransport canned = aPaidCharge();
    List<String> resets = new ArrayList<>();
    CheckTransport failingTheLastReset =
        request -> {
          if (request.path().equals(RESET) && resets.add(request.path()) && resets.size() == 2) {
            throw new IllegalStateException("the reset failed");
          }
          return canned.send(request);
        };

    assertThatThrownBy(() -> checks.get(1).observe(failingTheLastReset))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("the reset failed")
        .hasNoSuppressedExceptions();
    CheckRequest last = canned.sent().get(canned.sent().size() - 1);
    assertThat(last.method() + " " + last.path() + " " + last.body())
        .isEqualTo("PUT " + CONFIG + " {\"clock\":{}}");
  }

  @Test
  void a_failed_observation_is_the_failure_reported_with_each_failed_undoing_kept_beside_it() {
    CannedTransport canned = aPaidCharge().answering("GET", KEYS, 200, "<html>");
    List<String> resets = new ArrayList<>();
    CheckTransport failingEveryUndoing =
        request -> {
          if (request.path().equals(RESET) && resets.add(request.path()) && resets.size() == 2) {
            throw new IllegalStateException("the reset failed");
          }
          if (request.path().equals(CONFIG) && "{\"clock\":{}}".equals(request.body())) {
            throw new IllegalStateException("the clock stayed pinned");
          }
          return canned.send(request);
        };

    assertThatThrownBy(() -> checks.get(1).observe(failingEveryUndoing))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("the answer is not the JSON it publishes")
        .satisfies(
            reported ->
                assertThat(reported.getSuppressed())
                    .extracting(Throwable::getMessage)
                    .containsExactly("the reset failed", "the clock stayed pinned"));
  }

  @Test
  void an_error_thrown_while_observing_still_lets_the_run_reset_and_its_clock_return() {
    CannedTransport canned = aPaidCharge();
    AssertionError broke = new AssertionError("the wire broke");
    CheckTransport breakingOnTheKeys =
        request -> {
          if (request.method().equals("GET") && request.path().equals(KEYS)) {
            throw broke;
          }
          return canned.send(request);
        };

    assertThatThrownBy(() -> checks.get(1).observe(breakingOnTheKeys)).isSameAs(broke);
    assertThat(theLastTwoSent(canned))
        .containsExactly(
            "POST " + RESET + " {\"scope\":\"TEST_RUN\"}", "PUT " + CONFIG + " {\"clock\":{}}");
  }

  @Test
  void a_clock_release_the_control_api_refuses_is_reported_as_a_failure() {
    CannedTransport canned =
        aPaidCharge()
            .answeringInTurn(
                "PUT", CONFIG, ok("{}"), new CheckResponse(500, Map.of(), "{\"error\":\"x\"}"));

    assertThatThrownBy(() -> checks.get(1).observe(canned))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("undoing PUT /__simulator/autra/config answered 500");
  }

  @Test
  void a_reset_the_control_api_refuses_is_reported_and_the_clock_still_returns() {
    CannedTransport canned =
        aPaidCharge()
            .answeringInTurn("POST", RESET, ok("{}"), new CheckResponse(404, Map.of(), "{}"));

    assertThatThrownBy(() -> checks.get(1).observe(canned))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("undoing POST /__simulator/autra/reset answered 404");
    assertThat(theLastTwoSent(canned))
        .containsExactly(
            "POST " + RESET + " {\"scope\":\"TEST_RUN\"}", "PUT " + CONFIG + " {\"clock\":{}}");
  }

  @Test
  void a_failure_the_compiler_never_declared_is_reported_wrapped_once_both_undoings_ran() {
    CannedTransport canned = aPaidCharge();
    Exception closed = new java.io.IOException("the socket closed");
    CheckTransport closingOnTheKeys =
        request -> {
          if (request.method().equals("GET") && request.path().equals(KEYS)) {
            return AutraPixBankingChecksTest.<RuntimeException>thrownUndeclared(closed);
          }
          return canned.send(request);
        };

    assertThatThrownBy(() -> checks.get(1).observe(closingOnTheKeys))
        .isInstanceOf(IllegalStateException.class)
        .hasCause(closed);
    assertThat(theLastTwoSent(canned))
        .containsExactly(
            "POST " + RESET + " {\"scope\":\"TEST_RUN\"}", "PUT " + CONFIG + " {\"clock\":{}}");
  }

  @Test
  void a_clock_that_fails_to_return_is_reported_even_when_the_check_observed_everything() {
    CannedTransport canned = aPaidCharge();
    CheckTransport failingTheClock =
        request -> {
          if (request.path().equals(CONFIG) && "{\"clock\":{}}".equals(request.body())) {
            throw new IllegalStateException("the clock stayed pinned");
          }
          return canned.send(request);
        };

    assertThatThrownBy(() -> checks.get(1).observe(failingTheClock))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("the clock stayed pinned");
  }

  @Test
  void the_account_it_configures_holds_the_banking_identity_and_the_acquiring_webhook_secret() {
    CannedTransport transport = aPaidCharge();

    runner.run(List.of(checks.get(1)), transport);

    assertThat(theSent(transport, "PUT", CONFIG).body())
        .isEqualTo(
            "{\"accounts\":[{\"accountId\":\"merchant-1\",\"configuration\":{"
                + "\"clientId\":\"smoke-client-000000000000000000000001\","
                + "\"clientSecret\":\"smoke-secret-000000000000000000000002\","
                + "\"documentId\":\"25055662000190\","
                + "\"bankingAccountUuid\":\"550e8400-e29b-41d4-a716-446655440000\","
                + "\"tenantId\":\"016a5e60-651e-471f-9dcb-5a32ad0a53c4\","
                + "\"ownerId\":\"smoke-owner\","
                + "\"webhookSecret\":\"smoke-webhook-secret-000000000000000000000003\"}}]}");
    assertThat(theRoutesSent(transport).get(0)).isEqualTo("POST " + RESET);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.01", "10.50", "20.00", "20"})
  void a_sample_refunding_what_the_payment_covers_is_refunded_as_written(String amount) {
    assertThat(AutraPixBankingChecks.aRefundThePaymentCovers("autra/sample", amount))
        .isEqualTo(amount);
  }

  @ParameterizedTest
  @ValueSource(strings = {"20.01", "0", "0.00", "-1", "ten"})
  void a_sample_refunding_what_the_payment_cannot_cover_is_refused_at_startup(String amount) {
    assertThatThrownBy(() -> AutraPixBankingChecks.aRefundThePaymentCovers("autra/sample", amount))
        .isInstanceOf(MalformedVendorSampleException.class)
        .hasMessage(
            "autra/sample refunds "
                + amount
                + ", which the payment of 20.00 the refund check makes cannot cover");
  }

  @Test
  void the_refund_check_holds_when_the_refund_reads_back_completed_and_its_event_is_delivered() {
    SmokeRun run = runner.run(List.of(checks.get(2)), aRefund());

    assertThat(run.verdicts()).singleElement().isInstanceOf(SmokeVerdict.Passed.class);
  }

  @Test
  void the_refund_names_the_end_to_end_the_payment_event_carried_and_the_guides_refund() {
    CannedTransport transport = aRefund();

    runner.run(List.of(checks.get(2)), transport);

    assertThat(theSent(transport, "POST", REVERSALS).body())
        .isEqualTo(
            "{\"accountUuid\":\"550e8400-e29b-41d4-a716-446655440000\","
                + "\"originalEndToEnd\":\"E2E-1\",\"amount\":10.50,\"reason\":\"REFUND\","
                + "\"idempotencyKey\":\"refund-order-123\"}");
    assertThat(theRoutesSent(transport))
        .containsSubsequence("POST " + REVERSALS, "GET " + THE_REVERSAL);
  }

  @Test
  void the_refund_check_fails_naming_the_event_when_no_delivery_names_the_refund() {
    for (String elsewhere :
        List.of(
            THE_REFUND_WAS_DELIVERED_BESIDE_THE_PAYMENT.replace("cmV2LTE\"", "cmV2LTI\""),
            THE_REFUND_WAS_DELIVERED_BESIDE_THE_PAYMENT.replace(
                "\"accountUuid\":[\"550e8400-e29b-41d4-a716-446655440000\"],\"amount\":[\"10.50\"]",
                "\"accountUuid\":[\"another\"],\"amount\":[\"10.50\"]"))) {
      CannedTransport transport =
          aRefund().answeringInTurn("GET", WEBHOOKS, ok(THE_PAYMENT_WAS_DELIVERED), ok(elsewhere));

      SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));
      assertThat(failed.field()).isEqualTo("webhook.eventType");
      assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
    }
  }

  @Test
  void
      the_refund_check_finds_the_refund_behind_a_payment_delivered_to_its_account_for_its_amount() {
    String paymentFirst =
        "[{\"providerObjectId\":\"pix-banking:charge:bWVyY2hhbnQtMQ:NTUwZTg0MDAtZTI5Yi00MWQ0LWE3MTYtNDQ2NjU1NDQwMDAw:Y2hnLTE\","
            + "\"payload\":{\"eventType\":[\"pix_payment.received\"],\"status\":[\"RECEIVED\"],"
            + "\"accountUuid\":[\"550e8400-e29b-41d4-a716-446655440000\"],\"amount\":[\"10.50\"]}},"
            + "{\"providerObjectId\":\"pix-banking:reversal:bWVyY2hhbnQtMQ:NTUwZTg0MDAtZTI5Yi00MWQ0LWE3MTYtNDQ2NjU1NDQwMDAw:cmV2LTE\","
            + "\"payload\":{\"eventType\":[\"pix_reversal.completed\"],\"status\":[\"COMPLETED\"],"
            + "\"accountUuid\":[\"550e8400-e29b-41d4-a716-446655440000\"],\"amount\":[\"10.50\"]}}]";
    CannedTransport transport =
        aRefund().answeringInTurn("GET", WEBHOOKS, ok(THE_PAYMENT_WAS_DELIVERED), ok(paymentFirst));

    SmokeRun run = runner.run(List.of(checks.get(2)), transport);

    assertThat(run.verdicts()).singleElement().isInstanceOf(SmokeVerdict.Passed.class);
  }

  @Test
  void the_refund_check_fails_naming_the_event_type_the_delivery_of_the_refund_carried_otherwise() {
    CannedTransport transport =
        aRefund()
            .answeringInTurn(
                "GET",
                WEBHOOKS,
                ok(THE_PAYMENT_WAS_DELIVERED),
                ok(
                    THE_REFUND_WAS_DELIVERED_BESIDE_THE_PAYMENT.replace(
                        "\"eventType\":[\"pix_reversal.completed\"]",
                        "\"eventType\":[\"pix_reversal.received\"]")));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));
    assertThat(failed.field()).isEqualTo("webhook.eventType");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_AS_PUBLISHED);
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-reversal-completed");
  }

  @Test
  void the_refund_check_fails_naming_the_status_the_refund_event_carried_otherwise() {
    CannedTransport transport =
        aRefund()
            .answeringInTurn(
                "GET",
                WEBHOOKS,
                ok(THE_PAYMENT_WAS_DELIVERED),
                ok(
                    THE_REFUND_WAS_DELIVERED_BESIDE_THE_PAYMENT.replace(
                        "\"status\":[\"COMPLETED\"],\"accountUuid\":[\"550e8400",
                        "\"status\":[\"FAILED\"],\"accountUuid\":[\"550e8400")));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));
    assertThat(failed.field()).isEqualTo("webhook.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_AS_PUBLISHED);
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-reversal-completed");
  }

  @Test
  void the_refund_check_observes_no_event_in_deliveries_that_are_not_a_list() {
    CannedTransport transport =
        aRefund().answeringInTurn("GET", WEBHOOKS, ok(THE_PAYMENT_WAS_DELIVERED), ok("{}"));

    assertThat(theFailure(runner.run(List.of(checks.get(2)), transport)).field())
        .isEqualTo("webhook.eventType");
  }

  @Test
  void the_refund_check_fails_naming_the_status_when_the_refund_reads_back_accepted() {
    CannedTransport transport =
        aRefund().answering("GET", THE_REVERSAL, 200, "{\"status\":\"ACCEPTED\"}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));
    assertThat(failed.field()).isEqualTo("reversal.status");
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-reversal-completed");
  }

  @Test
  void no_refund_is_sent_when_the_payment_event_carried_no_end_to_end() {
    CannedTransport transport =
        aRefund()
            .answering(
                "GET", WEBHOOKS, 200, THE_PAYMENT_WAS_DELIVERED.replace("\"endToEnd\"", "\"e\""));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + REVERSALS);
    assertThat(failed.field()).isEqualTo("reversal.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void a_refund_of_a_payment_no_key_allowed_is_reported_as_not_observed_and_never_sent() {
    CannedTransport transport = aRefund().answering("POST", KEYS, 200, "{}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + REVERSALS);
    assertThat(failed.field()).isEqualTo("reversal.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void a_refund_of_a_charge_answered_without_a_qr_code_is_reported_as_not_observed() {
    CannedTransport transport =
        aRefund().answering("POST", CHARGES, 200, "{\"id\":\"chg-1\",\"status\":\"ACTIVE\"}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(2)), transport));

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + REVERSALS);
    assertThat(failed.field()).isEqualTo("reversal.status");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void a_refund_answered_without_an_id_is_never_read_back() {
    CannedTransport transport = aRefund().answering("POST", REVERSALS, 200, "{}");

    runner.run(List.of(checks.get(2)), transport);

    assertThat(theRoutesSent(transport)).doesNotContain("GET " + THE_REVERSAL);
  }

  @Test
  void the_window_check_holds_when_a_refund_ninety_one_days_on_is_refused_as_published() {
    SmokeRun run = runner.run(List.of(checks.get(3)), aLateRefund());

    assertThat(run.verdicts()).singleElement().isInstanceOf(SmokeVerdict.Passed.class);
  }

  @Test
  void the_window_check_pays_at_a_pinned_moment_and_refunds_ninety_one_days_later_on_a_new_token() {
    CannedTransport transport = aLateRefund();

    runner.run(List.of(checks.get(3)), transport);

    assertThat(theRoutesSent(transport))
        .containsSubsequence(
            "PUT " + CONFIG,
            "PUT " + CONFIG,
            "POST " + TOKEN + "?grant_type=client_credentials",
            "POST " + CHARGES,
            "POST " + ADVANCE,
            "POST " + TOKEN + "?grant_type=client_credentials",
            "POST " + REVERSALS);
    assertThat(theBodiesSentTo(transport, "PUT", CONFIG))
        .contains("{\"clock\":{\"fixedNow\":\"2026-11-26T15:04:05Z\"}}");
    assertThat(theSent(transport, "POST", ADVANCE).body()).isEqualTo("{\"advanceBy\":\"P91D\"}");
  }

  @Test
  void the_window_check_fails_naming_the_status_when_the_late_refund_is_refused_otherwise() {
    CannedTransport transport =
        aLateRefund()
            .answering(
                "POST",
                REVERSALS,
                400,
                "{\"errors\":[{\"code\":\"REFUND_WINDOW_EXPIRED\",\"msg\":\"late\"}]}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(3)), transport));
    assertThat(failed.field()).isEqualTo("httpStatus");
    assertThat(failed.provenance().sample()).isEqualTo("autra/pix-reversal-window-expired");
  }

  @Test
  void the_window_check_fails_naming_the_code_when_the_late_refund_is_accepted() {
    CannedTransport transport =
        aLateRefund().answering("POST", REVERSALS, 409, "{\"id\":\"rev-1\"}");

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(3)), transport));
    assertThat(failed.field()).isEqualTo("errors.code");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void the_clock_is_not_moved_when_the_payment_event_carried_no_end_to_end() {
    CannedTransport transport =
        aLateRefund()
            .answering(
                "GET", WEBHOOKS, 200, THE_PAYMENT_WAS_DELIVERED.replace("\"endToEnd\"", "\"e\""));

    SmokeVerdict.Failed failed = theFailure(runner.run(List.of(checks.get(3)), transport));

    assertThat(theRoutesSent(transport)).doesNotContain("POST " + ADVANCE, "POST " + REVERSALS);
    assertThat(failed.field()).isEqualTo("httpStatus");
    assertThat(failed.kind()).isEqualTo(FailureKind.NOT_OBSERVED);
  }

  @Test
  void a_subscription_secret_is_named_by_whether_it_is_the_acquiring_one() {
    assertThat(AutraPixBankingChecks.theSecretItSignsWith("s-1", "s-1"))
        .isEqualTo("the acquiring webhook secret");
    assertThat(AutraPixBankingChecks.theSecretItSignsWith("s-2", "s-1"))
        .isEqualTo("another secret");
    assertThat(AutraPixBankingChecks.theSecretItSignsWith(null, "s-1")).isNull();
  }

  private static CannedTransport prepared() {
    return new CannedTransport()
        .answering("POST", RESET, 200, "{}")
        .answering("PUT", CONFIG, 200, "{}")
        .answering("POST", TOKEN, 200, A_TOKEN_WAS_MINTED);
  }

  private static CannedTransport keys() {
    return prepared().answering("POST", KEYS, 200, A_KEY_WAS_CREATED);
  }

  private static CannedTransport aPaidCharge() {
    return keys()
        .answering("GET", KEYS, 200, "{\"items\":[]}")
        .answering(
            "PUT",
            SUBSCRIPTION,
            200,
            "{\"secret\":\"" + THE_SECRET_THE_FIRST_CHECK_CONFIGURES + "\"}")
        .answering("POST", CHARGES, 200, A_CHARGE_WAS_CREATED)
        .answering("GET", THE_PAGE, 200, THE_PAGE_OFFERS_A_PAYMENT)
        .answering("POST", THE_PAGE, 200, "<!doctype html>")
        .answering("GET", THE_CHARGE, 200, "{\"status\":\"COMPLETED\"}")
        .answering("GET", WEBHOOKS, 200, THE_PAYMENT_WAS_DELIVERED);
  }

  private static CannedTransport aRefund() {
    return aPaidCharge()
        .answering("POST", REVERSALS, 200, "{\"id\":\"rev-1\",\"status\":\"ACCEPTED\"}")
        .answering("GET", THE_REVERSAL, 200, "{\"status\":\"COMPLETED\"}")
        .answeringInTurn(
            "GET",
            WEBHOOKS,
            ok(THE_PAYMENT_WAS_DELIVERED),
            ok(THE_REFUND_WAS_DELIVERED_BESIDE_THE_PAYMENT));
  }

  private static CannedTransport aLateRefund() {
    return aPaidCharge()
        .answering("POST", ADVANCE, 200, "{}")
        .answering(
            "POST",
            REVERSALS,
            409,
            "{\"errors\":[{\"code\":\"REFUND_WINDOW_EXPIRED\",\"msg\":\"late\"}]}");
  }

  @SuppressWarnings("unchecked")
  private static <T extends Throwable> CheckResponse thrownUndeclared(Throwable thrown) throws T {
    throw (T) thrown;
  }

  private static CheckResponse ok(String body) {
    return new CheckResponse(200, Map.of(), body);
  }

  private static List<String> creditedBy(ContractCheck check) {
    return check.expectations().stream()
        .map(
            expectation ->
                expectation.field()
                    + " from "
                    + expectation.published().provenance().sample()
                    + ", "
                    + expectation.published().provenance().evidence().rendered()
                    + ", "
                    + expectation.published().provenance().source())
        .toList();
  }

  private static List<String> expectedBy(ContractCheck check) {
    return check.expectations().stream()
        .map(expectation -> expectation.field() + "=" + expectation.published().value())
        .toList();
  }

  private static List<String> theRoutesSent(CannedTransport transport) {
    return transport.sent().stream().map(sent -> sent.method() + " " + sent.path()).toList();
  }

  private static List<String> theBodiesSentTo(
      CannedTransport transport, String method, String path) {
    return transport.sent().stream()
        .filter(sent -> sent.method().equals(method) && sent.path().equals(path))
        .map(sent -> String.valueOf(sent.body()))
        .toList();
  }

  private static List<String> theLastTwoSent(CannedTransport transport) {
    List<CheckRequest> sent = transport.sent();
    return sent.subList(sent.size() - 2, sent.size()).stream()
        .map(request -> request.method() + " " + request.path() + " " + request.body())
        .toList();
  }

  private static CheckRequest theSent(CannedTransport transport, String method, String path) {
    for (CheckRequest sent : transport.sent()) {
      if (method.equals(sent.method()) && sent.path().startsWith(path)) {
        return sent;
      }
    }
    throw new AssertionError("no " + method + " " + path + " was sent");
  }

  private static SmokeVerdict.Failed theFailure(SmokeRun run) {
    assertThat(run.verdicts()).singleElement().isInstanceOf(SmokeVerdict.Failed.class);
    return (SmokeVerdict.Failed) run.verdicts().get(0);
  }
}
