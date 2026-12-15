package dev.marcinromanowski.pspsim.provider.autra;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

class AutraBankingReversalScreenIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-reversal-screen-it");
  private static final TestRunId OTHER = TestRunId.of("autra-reversal-screen-other-it");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String OTHER_BANK = "550e8400-e29b-41d4-a716-446655440001";
  private static final String CHARGES = "/v1/banking/pix/charges/immediate";
  private static final String REVERSALS = "/v1/banking/pix/reversals";
  private static final String REVERSE = "POST " + REVERSALS;
  private static final String THE_SCREEN = "/ui/x/autra/pix-banking";
  private static final String THE_EMPTY_LIST = "This test run holds no Pix Banking reversal.";
  private static final Pattern A_REFUSAL =
      Pattern.compile("(?s)<div class=\"refusal\">(.*?)</div>");
  private static final Pattern A_ROW_ID = Pattern.compile("<h3 class=\"id\">([^<]*)</h3>");
  @LocalServerPort private int port;
  @Autowired private AutraProvider provider;
  @Autowired private FixedTimes clock;
  @Autowired private JdbcClient jdbc;
  private RestClient http;
  private final HttpClient wire =
      HttpClient.newBuilder()
          .cookieHandler(new CookieManager())
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();
  private final Map<String, String> bearers = new HashMap<>();
  private final Map<String, String> pixKeys = new HashMap<>();
  private int charges;

  @BeforeEach
  void configured() {
    http = RestClient.create("http://localhost:" + port);
    configure(RUN, List.of(account("owner", BANK), account("other", OTHER_BANK)));
    bearers.put("owner", token(RUN, "owner"));
    bearers.put("other", token(RUN, "other"));
    pixKeys.put("owner", pixKeyOf(RUN, BANK, bearers.get("owner")));
    pixKeys.put("other", pixKeyOf(RUN, OTHER_BANK, bearers.get("other")));
  }

  @AfterEach
  void resetRuns() {
    reset(RUN);
    reset(OTHER);
  }

  @Test
  void a_run_with_no_reversal_says_so_in_the_words_of_the_charge_list() {
    String screen = theScreenOf(RUN);

    assertThat(theReversalsOn(screen)).contains(THE_EMPTY_LIST);
    assertThat(screen)
        .contains("This test run holds no Pix Banking charge.")
        .contains("<h2>Start a Pix Banking reversal</h2>");

    Paid paid = paid(RUN, "owner", BANK, "20");
    String id = acceptedId(reverseOverTheApi(RUN, "owner", byEndToEnd(BANK, paid, "5", "api-1")));

    assertThat(theReversalsOn(theScreenOf(RUN)))
        .doesNotContain(THE_EMPTY_LIST)
        .contains(reversalAddress("owner", BANK, id));
  }

  @Test
  void a_reversal_started_from_the_screen_is_the_use_cases_reversal_with_the_screen_origin() {
    Paid paid = paid(RUN, "owner", BANK, "20");

    HttpResponse<String> started =
        post(
            "/ui/objects/start",
            theReversalForm("owner", paid.endToEnd(), "7.50", "REFUND", "Pedido 7", "screen-1"));

    assertThat(started.statusCode()).isEqualTo(302);
    assertThat(URI.create(where(started)).getPath()).isEqualTo(THE_SCREEN);
    String screen = follow(started);
    var read = apiReversalByKey(RUN, "owner", BANK, "screen-1");
    String id = read.text("id").orElseThrow();
    String address = reversalAddress("owner", BANK, id);
    assertThat(screen)
        .contains("<div class=\"done\" role=\"status\">")
        .contains("The provider answered this start: autra answered with the id " + address);
    assertThat(read.text("status")).contains("COMPLETED");
    assertThat(read.text("reason")).contains("REFUND");
    assertThat(read.text("description")).contains("Pedido 7");
    assertThat(read.text("originalBusinessKey")).contains(paid.txId());
    assertThat(read.number("amount")).contains("7.50");
    assertThat(provider.state(RUN, address).orElseThrow().origin()).isEqualTo(ObjectOrigin.UI);
    String endToEnd = provider.state(RUN, address).orElseThrow().relatedObjects().get("endToEnd");
    assertThat(endToEnd).matches("E00000000202612041000[0-9A-F]{11}").isNotEqualTo(paid.endToEnd());
    assertThat(theRowOf(screen, address))
        .contains("<dt>endToEnd</dt><dd class=\"id\">" + endToEnd + "</dd>")
        .contains(">owner<", BANK, id, "screen-1", paid.endToEnd(), paid.txId())
        .contains("7.50</span> BRL", ">REFUND<", ">COMPLETED<", NOW.toString())
        .contains(
            "/ui/objects?provider=autra&amp;testRunId="
                + RUN.value()
                + "&amp;providerObjectId="
                + address)
        .doesNotContain("lastError");
    assertThat(theBalanceShownFor(screen, "owner")).isEqualByComparingTo("12.50");
    assertThat(theBalanceShownFor(screen, "owner")).isEqualByComparingTo(balanceOf(RUN, "owner"));
  }

  @Test
  void a_reversal_started_from_the_screen_under_a_faulted_settling_rule_is_stored_unconfirmed() {
    Paid paid = paid(RUN, "owner", BANK, "20");
    Map<String, Object> unconfirmed = new LinkedHashMap<>();
    unconfirmed.put("type", "PROCESSING_THEN_TERMINAL");
    unconfirmed.put("settlesAfterMs", 30_000L);
    unconfirmed.put("fault", "SERVER_ERROR");
    unconfirmed.put("httpStatus", 503);
    written(RUN, "owner", unconfirmed);

    HttpResponse<String> started =
        post(
            "/ui/objects/start",
            theReversalForm("owner", paid.endToEnd(), "7.50", "REFUND", "Pedido 7", "screen-1"));

    assertThat(started.statusCode()).isEqualTo(302);
    String screen = follow(started);
    var read = apiReversalByKey(RUN, "owner", BANK, "screen-1");
    String address = reversalAddress("owner", BANK, read.text("id").orElseThrow());
    assertThat(screen)
        .contains("The provider answered this start: autra answered with the id " + address);
    assertThat(read.text("status")).contains("FAILED");
    assertThat(read.text("lastError"))
        .contains("The outcome of this reversal is not confirmed yet.");
    assertThat(theRowOf(screen, address))
        .contains(">FAILED<")
        .contains("<dt>lastError</dt>")
        .contains("The outcome of this reversal is not confirmed yet.");
    assertThat(theBalanceShownFor(screen, "owner")).isEqualByComparingTo("12.50");

    clock.pin(RUN, NOW.plusSeconds(30));
    String landed = theScreenOf(RUN);

    assertThat(theRowOf(landed, address)).contains(">COMPLETED<").doesNotContain("lastError");
    assertThat(theBalanceShownFor(landed, "owner")).isEqualByComparingTo("12.50");
  }

  @Test
  void a_reversal_started_through_the_control_route_records_the_control_origin() {
    Paid paid = paid(RUN, "owner", BANK, "20");

    ResponseEntity<String> started =
        originate(
            RUN,
            "owner",
            "originalEndToEnd=" + paid.endToEnd(),
            "amount=4",
            "reason=WITHDRAW_ERROR",
            "idempotencyKey=control-1");

    assertThat(started.getStatusCode().value()).as(started.getBody()).isEqualTo(201);
    String address =
        AutraJsonReader.objectIn(String.valueOf(started.getBody()))
            .orElseThrow()
            .text("providerObjectId")
            .orElseThrow();
    var read = apiReversalByKey(RUN, "owner", BANK, "control-1");
    assertThat(address).isEqualTo(reversalAddress("owner", BANK, read.text("id").orElseThrow()));
    assertThat(read.text("reason")).contains("WITHDRAW_ERROR");
    assertThat(read.text("dockReasonCode")).contains("SL02");
    assertThat(provider.state(RUN, address).orElseThrow().origin())
        .isEqualTo(ObjectOrigin.CONTROL_API);
    assertThat(balanceOf(RUN, "owner")).isEqualByComparingTo("16");

    ResponseEntity<String> replayed =
        originate(
            RUN,
            "owner",
            "originalEndToEnd=" + paid.endToEnd(),
            "amount=4.00",
            "reason=WITHDRAW_ERROR",
            "idempotencyKey=control-1");

    assertThat(replayed.getStatusCode().value()).isEqualTo(201);
    assertThat(String.valueOf(replayed.getBody())).contains(address);
    assertThat(balanceOf(RUN, "owner"))
        .as("the same key and validated data replay the reversal and debit nothing again")
        .isEqualByComparingTo("16");
  }

  @Test
  void
      a_rejected_start_names_the_failed_reversal_its_refusal_names_on_its_trail_row_from_either_surface() {
    Paid paid = paid(RUN, "owner", BANK, "20");

    ResponseEntity<String> fromTheControlRoute =
        originate(
            RUN,
            "owner",
            "originalEndToEnd=" + paid.endToEnd(),
            "amount=20.01",
            "reason=REFUND",
            "idempotencyKey=control-over");
    String fromTheScreen =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm(
                        "owner", paid.endToEnd(), "20.01", "REFUND", "", "screen-over"))));

    assertThat(fromTheControlRoute.getStatusCode().value()).isEqualTo(422);
    assertThat(fromTheControlRoute.getBody())
        .as("the control route answers the refusal in Autra's words and nothing else")
        .isEqualTo(
            "{\"message\":\"Autra Banking answered HTTP 422: {\\\"errors\\\":[{\\\"code\\\":"
                + "\\\"REVERSAL_REJECTED\\\",\\\"msg\\\":\\\"The reversals of the original Pix"
                + " would exceed its amount.\\\"}]}\"}");
    assertThat(fromTheScreen)
        .contains("Autra Banking answered HTTP 422")
        .contains("REVERSAL_REJECTED");
    assertThat(
            jdbc.sql(
                    "select path || ' ' || origin || ' ' || provider_object_id from simulator_audit_record where test_run_id = ? and http_status = 422 and path in ('/__simulator/autra/originations', '/ui/objects/start') order by seq")
                .param(RUN.value())
                .query(String.class)
                .list())
        .as("each rejected start names the FAILED reversal its refusal names")
        .containsExactly(
            "/__simulator/autra/originations CONTROL_API "
                + reversalAddress("owner", BANK, idUnder("control-over")),
            "/ui/objects/start UI " + reversalAddress("owner", BANK, idUnder("screen-over")));
  }

  @Test
  void a_start_repeating_a_held_key_with_other_data_answers_the_reversal_that_key_holds() {
    Paid paid = paid(RUN, "owner", BANK, "20");
    ResponseEntity<String> held =
        originate(
            RUN,
            "owner",
            "originalEndToEnd=" + paid.endToEnd(),
            "amount=4",
            "reason=WITHDRAW_ERROR",
            "idempotencyKey=control-held");
    assertThat(held.getStatusCode().value()).as(held.getBody()).isEqualTo(201);

    ResponseEntity<String> repeated =
        originate(
            RUN,
            "owner",
            "originalEndToEnd=" + paid.endToEnd(),
            "amount=5",
            "reason=REFUND",
            "idempotencyKey=control-held");

    assertThat(repeated.getStatusCode().value()).as(repeated.getBody()).isEqualTo(201);
    String address = reversalAddress("owner", BANK, idUnder("control-held"));
    assertThat(
            AutraJsonReader.objectIn(String.valueOf(repeated.getBody()))
                .orElseThrow()
                .text("providerObjectId"))
        .contains(address);
    assertThat(apiReversalByKey(RUN, "owner", BANK, "control-held").text("reason"))
        .as("the body is not compared, so the reversal the key holds is answered unchanged")
        .contains("WITHDRAW_ERROR");
    assertThat(
            jdbc.sql("select count(*) from autra_banking_pix_reversal where test_run_id = ?")
                .param(RUN.value())
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(balanceOf(RUN, "owner")).isEqualByComparingTo("16");
  }

  @Test
  void the_list_follows_the_run_clock_through_a_held_reversal_and_shows_its_last_error() {
    Paid paid = paid(RUN, "owner", BANK, "20");
    String rule = written(RUN, "owner", settlingAs("AM04", 30_000L));
    String held =
        acceptedId(reverseOverTheApi(RUN, "owner", byEndToEnd(BANK, paid, "5", "held-1")));
    String heldAddress = reversalAddress("owner", BANK, held);

    String accepted = theScreenOf(RUN);

    assertThat(theRowOf(accepted, heldAddress)).contains(">ACCEPTED<").doesNotContain("lastError");
    assertThat(theBalanceShownFor(accepted, "owner"))
        .as("a reversal that will fail holds its amount from the projected balance while ACCEPTED")
        .isEqualByComparingTo("15");
    assertThat(theBalanceShownFor(accepted, "owner")).isEqualByComparingTo(balanceOf(RUN, "owner"));

    clock.pin(RUN, NOW.plusMillis(29_999));
    assertThat(theRowOf(theScreenOf(RUN), heldAddress)).contains(">ACCEPTED<");

    clock.pin(RUN, NOW.plusSeconds(30));
    String failed = theScreenOf(RUN);

    assertThat(theRowOf(failed, heldAddress))
        .contains(">FAILED<")
        .contains("<dt>lastError</dt>")
        .contains(">AM04<");
    assertThat(theBalanceShownFor(failed, "owner")).isEqualByComparingTo("20");
    assertThat(theBalanceShownFor(failed, "owner")).isEqualByComparingTo(balanceOf(RUN, "owner"));

    clock.pin(RUN, NOW.plusSeconds(31));
    bearers.put("owner", token(RUN, "owner"));
    forget(RUN, rule);
    String later =
        acceptedId(reverseOverTheApi(RUN, "owner", byEndToEnd(BANK, paid, "3", "later-1")));

    assertThat(theRowIdsOn(theScreenOf(RUN)))
        .as("the reversals are listed newest first")
        .containsExactly(reversalAddress("owner", BANK, later), heldAddress);
  }

  @Test
  void a_refusal_by_autra_is_shown_on_the_screen_with_its_code_and_message() {
    Paid paid = paid(RUN, "owner", BANK, "20");

    String overTheOriginal =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm("owner", paid.endToEnd(), "20.01", "REFUND", "", "over-1"))));

    assertThat(overTheOriginal)
        .contains("Autra Banking answered HTTP 422")
        .contains("REVERSAL_REJECTED")
        .contains("The reversals of the original Pix would exceed its amount.");

    jdbc.sql(
            "update autra_banking_balance set balance = 1 where test_run_id = ? and account_id = ?")
        .params(RUN.value(), "owner")
        .update();
    String withoutTheBalance =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm("owner", paid.endToEnd(), "2", "REFUND", "", "short-1"))));

    assertThat(withoutTheBalance)
        .contains("Autra Banking answered HTTP 422")
        .contains("REVERSAL_REJECTED")
        .contains("The account balance does not cover the reversal amount.");

    clock.pin(RUN, paid.paidAt().plus(Duration.ofDays(90)));
    String afterTheWindow =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm("owner", paid.endToEnd(), "1", "REFUND", "", "late-1"))));

    assertThat(afterTheWindow)
        .contains("Autra Banking answered HTTP 409")
        .contains("REFUND_WINDOW_EXPIRED")
        .contains("A REFUND reversal is accepted for 90 days after the original Pix was paid.");
    String shortOfTheBalance = reversalAddress("owner", BANK, idUnder("short-1"));
    String screen = theScreenOf(RUN);
    assertThat(theRowIdsOn(screen))
        .as(
            "both rejections at submission are listed newest first and the closed window stored none")
        .containsExactly(shortOfTheBalance, reversalAddress("owner", BANK, idUnder("over-1")));
    assertThat(theRowOf(screen, shortOfTheBalance))
        .contains("FAILED", "The account balance does not cover the reversal amount.");
  }

  @Test
  void a_refused_start_comes_back_in_the_reversal_form_and_not_in_the_charge_form() {
    paid(RUN, "owner", BANK, "20");

    HttpResponse<String> refused =
        post(
            "/ui/objects/start",
            theReversalForm("owner", "E2EOFNOPAYMENT", "20.01", "MED_FRAUD", "Pedido 9", "back-1"));

    assertThat(refused.statusCode()).isEqualTo(302);
    assertThat(URI.create(where(refused)).getPath()).isEqualTo(THE_SCREEN);
    String screen = follow(refused);
    assertThat(theRefusalOn(screen)).contains("ORIGINAL_NOT_FOUND");
    assertThat(theInputOn(screen, "reversalAmount")).contains("value=\"20.01\"");
    assertThat(theInputOn(screen, "reason")).contains("value=\"MED_FRAUD\"");
    assertThat(theInputOn(screen, "reversalDescription")).contains("value=\"Pedido 9\"");
    assertThat(theInputOn(screen, "reversalIdempotencyKey"))
        .as("a refusal that stored nothing leaves the key free, so it comes back")
        .contains("value=\"back-1\"");
    assertThat(theInputOn(screen, "originalEndToEnd")).contains("value=\"E2EOFNOPAYMENT\"");
    assertThat(theInputOn(screen, "amount"))
        .as("the charge form reads amount too, and it was not the form the tester submitted")
        .contains("value=\"\"");
    assertThat(theInputOn(screen, "idempotencyKey")).contains("value=\"\"");
  }

  @Test
  void a_rejected_start_comes_back_with_every_value_but_the_key_its_failed_reversal_holds() {
    Paid paid = paid(RUN, "owner", BANK, "20");

    String screen =
        follow(
            post(
                "/ui/objects/start",
                theReversalForm(
                    "owner", paid.endToEnd(), "20.01", "MED_FRAUD", "Pedido 9", "taken-1")));
    Map<String, String> onTheWizard =
        theReversalForm("owner", paid.endToEnd(), "20.01", "MED_FRAUD", "Pedido 9", "taken-2");
    onTheWizard.remove("returnTo");
    String wizard = post("/ui/objects/start", onTheWizard).body();

    assertThat(theRefusalOn(screen)).contains("REVERSAL_REJECTED");
    assertThat(theInputOn(screen, "reversalAmount")).contains("value=\"20.01\"");
    assertThat(theInputOn(screen, "reason")).contains("value=\"MED_FRAUD\"");
    assertThat(theInputOn(screen, "reversalDescription")).contains("value=\"Pedido 9\"");
    assertThat(theInputOn(screen, "originalEndToEnd"))
        .contains("value=\"" + paid.endToEnd() + "\"");
    assertThat(theInputOn(screen, "reversalIdempotencyKey"))
        .as("the FAILED reversal holds the key, and a resubmission would only answer it")
        .contains("value=\"\"");
    assertThat(theRefusalOn(wizard)).contains("REVERSAL_REJECTED");
    assertThat(theInputOn(wizard, "amount")).contains("value=\"20.01\"");
    assertThat(theInputOn(wizard, "description")).contains("value=\"Pedido 9\"");
    assertThat(theInputOn(wizard, "idempotencyKey"))
        .as("the Start a payment screen hands back the same values")
        .contains("value=\"\"");
    assertThat(idUnder("taken-1")).isNotEqualTo(idUnder("taken-2"));
  }

  @Test
  void a_start_the_core_cannot_read_and_a_refusal_through_the_control_route_name_what_is_missing() {
    Paid paid = paid(RUN, "owner", BANK, "20");

    String missingReason =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm("owner", paid.endToEnd(), "1", "", "", ""))));

    assertThat(missingReason).contains("Start a Pix Banking reversal cannot start without reason");

    ResponseEntity<String> refused =
        originate(
            RUN, "owner", "originalEndToEnd=" + paid.endToEnd(), "amount=1", "reason=REFUNDED");

    assertThat(refused.getStatusCode().value()).isEqualTo(422);
    assertThat(refused.getBody())
        .contains("INVALID_REASON")
        .contains("reason must be REFUND, WITHDRAW_ERROR, MED_OPERATIONAL or MED_FRAUD.");
  }

  @Test
  void the_screen_keeps_each_account_and_banking_account_to_its_own_reversals_and_balance() {
    Paid owners = paid(RUN, "owner", BANK, "20");
    Paid others = paid(RUN, "other", OTHER_BANK, "10");
    String ownersReversal =
        acceptedId(reverseOverTheApi(RUN, "owner", byEndToEnd(BANK, owners, "5", "own-1")));
    follow(
        post(
            "/ui/objects/start",
            theReversalForm("other", others.endToEnd(), "2", "REFUND", "", "other-1")));
    String othersReversal =
        apiReversalByKey(RUN, "other", OTHER_BANK, "other-1").text("id").orElseThrow();

    String screen = theScreenOf(RUN);

    assertThat(theRowOf(screen, reversalAddress("owner", BANK, ownersReversal)))
        .contains(">owner<", BANK, owners.endToEnd())
        .doesNotContain(OTHER_BANK);
    assertThat(theRowOf(screen, reversalAddress("other", OTHER_BANK, othersReversal)))
        .contains(">other<", OTHER_BANK, others.endToEnd())
        .doesNotContain(BANK + "<");
    assertThat(theBalanceShownFor(screen, "owner")).isEqualByComparingTo("15");
    assertThat(theBalanceShownFor(screen, "other")).isEqualByComparingTo("8");

    String crossed =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm("other", owners.endToEnd(), "1", "REFUND", "", "cross-1"))));

    assertThat(crossed)
        .as("a payment another banking account received is no original of this one")
        .contains("404")
        .contains("ORIGINAL_NOT_FOUND");
  }

  @Test
  void the_screen_of_one_run_lists_none_of_the_reversals_of_another() {
    configure(OTHER, List.of(account("owner", BANK)));
    String otherBearer = token(OTHER, "owner");
    Paid elsewhere =
        paid(OTHER, "owner", BANK, otherBearer, pixKeyOf(OTHER, BANK, otherBearer), "20");
    String id =
        acceptedId(
            as(
                HttpMethod.POST,
                REVERSALS,
                OTHER,
                otherBearer,
                byEndToEnd(BANK, elsewhere, "5", "elsewhere-1")));

    assertThat(theScreenOf(RUN))
        .doesNotContain(reversalAddress("owner", BANK, id))
        .contains(THE_EMPTY_LIST);
    assertThat(theScreenOf(OTHER)).contains(reversalAddress("owner", BANK, id));

    String fromTheOtherRun =
        theRefusalOn(
            follow(
                post(
                    "/ui/objects/start",
                    theReversalForm("owner", elsewhere.endToEnd(), "1", "REFUND", "", "run-1"))));

    assertThat(fromTheOtherRun).contains("ORIGINAL_NOT_FOUND");
  }

  @Test
  void a_refused_reversal_comes_back_on_the_banking_account_it_was_sent_on() {
    Paid owners = paid(RUN, "owner", BANK, "20");
    Paid others = paid(RUN, "other", OTHER_BANK, "10");

    String fromOther =
        follow(
            post(
                "/ui/objects/start",
                theReversalForm("other", others.endToEnd(), "10.01", "REFUND", "", "back-o")));
    String fromOwner =
        follow(
            post(
                "/ui/objects/start",
                theReversalForm("owner", owners.endToEnd(), "20.01", "REFUND", "", "back-w")));

    assertThat(theRefusalOn(fromOther)).contains("REVERSAL_REJECTED");
    assertThat(theAccountsChosenIn(fromOther, "reversalAccountId"))
        .as("a resubmit after a refusal went to whichever banking account the list drew first")
        .containsExactly("other");
    assertThat(theAccountsChosenIn(fromOwner, "reversalAccountId")).containsExactly("owner");
    assertThat(theAccountsChosenIn(fromOther, "accountId"))
        .as("the charge form was not the form the tester submitted")
        .isEmpty();
    assertThat(theAccountsChosenIn(theScreenOf(RUN), "reversalAccountId")).isEmpty();
  }

  @Test
  void a_refused_charge_comes_back_on_the_banking_account_it_was_sent_on() {
    String fromOther = follow(post("/ui/objects/start", theChargeForm("other", "abc")));
    String fromOwner = follow(post("/ui/objects/start", theChargeForm("owner", "abc")));

    assertThat(theRefusalOn(fromOther)).contains("Autra Banking answered HTTP 400");
    assertThat(theAccountsChosenIn(fromOther, "accountId"))
        .as("a resubmit after a refusal went to whichever banking account the list drew first")
        .containsExactly("other");
    assertThat(theAccountsChosenIn(fromOwner, "accountId")).containsExactly("owner");
    assertThat(theAccountsChosenIn(fromOther, "reversalAccountId"))
        .as("the reversal form was not the form the tester submitted")
        .isEmpty();
    assertThat(theInputOn(fromOther, "amount")).contains("value=\"abc\"");
  }

  @Test
  void the_reversal_form_suggests_the_payments_the_screen_lists_each_beside_its_account() {
    Paid owners = paid(RUN, "owner", BANK, "20");
    Paid others = paid(RUN, "other", OTHER_BANK, "10");

    String suggested = theDatalistOn(theScreenOf(RUN), "receivedPayments").replaceAll("\\s+", " ");

    assertThat(theInputOn(theScreenOf(RUN), "originalEndToEnd"))
        .contains("list=\"receivedPayments\"");
    assertThat(suggested)
        .contains(
            "<option value=\""
                + owners.endToEnd()
                + "\" label=\"owner: 20 BRL received by "
                + BANK
                + ", txId "
                + owners.txId()
                + "\">")
        .contains(
            "<option value=\""
                + others.endToEnd()
                + "\" label=\"other: 10 BRL received by "
                + OTHER_BANK
                + ", txId "
                + others.txId()
                + "\">");
  }

  @Test
  void the_wizard_suggests_the_end_to_ends_the_chosen_account_received_and_takes_any_other() {
    Paid owners = paid(RUN, "owner", BANK, "20");
    Paid others = paid(RUN, "other", OTHER_BANK, "10");

    String wizard =
        send(HttpRequest.newBuilder(
                    URI.create(
                        "http://localhost:"
                            + port
                            + "/ui/objects/new?provider=autra&testRunId="
                            + RUN.value()
                            + "&accountId=owner&startedAs="
                            + URLEncoder.encode(REVERSE, UTF_8)))
                .GET()
                .build())
            .body();

    assertThat(wizard)
        .contains(owners.endToEnd())
        .contains("20 BRL received by " + BANK + ", txId " + owners.txId())
        .doesNotContain(others.endToEnd());
    assertThat(wizard)
        .as("a box the core filled from a list would make ORIGINAL_NOT_FOUND unreachable")
        .containsPattern("<input\\s+id=\"originalEndToEnd\"\\s+type=\"text\"");
    assertThat(provider.theValuesThisTestRunHasAlreadyProducedFor(RUN, "other", "originalEndToEnd"))
        .extracting(offered -> offered.value())
        .containsExactly(others.endToEnd());
    assertThat(
            provider.theValuesThisTestRunHasAlreadyProducedFor(RUN, "nobody", "originalEndToEnd"))
        .isEmpty();
  }

  private record Paid(String txId, String endToEnd, Instant paidAt) {}

  private Paid paid(TestRunId run, String owner, String bank, String amount) {
    return paid(run, owner, bank, bearers.get(owner), pixKeys.get(owner), amount);
  }

  private Paid paid(
      TestRunId run, String owner, String bank, String bearer, String pixKey, String amount) {
    charges++;
    var created =
        object(
            as(
                HttpMethod.POST,
                CHARGES,
                run,
                bearer,
                "{\"accountUuid\":\""
                    + bank
                    + "\",\"pixKey\":\""
                    + pixKey
                    + "\",\"amount\":"
                    + amount
                    + ",\"idempotencyKey\":\"ABCDEFGHIJKLMNOPQRSTUVWXY"
                    + (char) ('A' + charges)
                    + "\"}"));
    String address = chargeAddress(owner, bank, created.text("id").orElseThrow());
    assertThat(
            provider.complete(
                new HostedCompletionRequest(
                    run, address, PayerOutcome.PAID, null, ObjectOrigin.CONTROL_API)))
        .isInstanceOf(HostedCompletionOutcome.Completed.class);
    var state = provider.state(run, address).orElseThrow();
    return new Paid(
        created.text("txId").orElseThrow(),
        state.relatedObjects().get("endToEnd"),
        Instant.parse(state.relatedObjects().get("paidAt")));
  }

  private static String byEndToEnd(String bank, Paid paid, String amount, String key) {
    return "{\"accountUuid\":\""
        + bank
        + "\",\"originalEndToEnd\":\""
        + paid.endToEnd()
        + "\",\"amount\":"
        + amount
        + ",\"reason\":\"REFUND\",\"idempotencyKey\":\""
        + key
        + "\"}";
  }

  private Map<String, String> theReversalForm(
      String accountId,
      String endToEnd,
      String amount,
      String reason,
      String description,
      String key) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("provider", "autra");
    form.put("testRunId", RUN.value());
    form.put("startedAs", REVERSE);
    form.put("returnTo", THE_SCREEN);
    form.put("accountId", accountId);
    form.put("field.originalEndToEnd", endToEnd);
    form.put("field.amount", amount);
    form.put("field.reason", reason);
    form.put("field.description", description);
    form.put("field.idempotencyKey", key);
    return form;
  }

  private ResponseEntity<String> originate(TestRunId run, String accountId, String... fields) {
    return http.post()
        .uri(
            builder ->
                builder
                    .path("/__simulator/autra/originations")
                    .queryParam("testRunId", run.value())
                    .queryParam("accountId", accountId)
                    .queryParam("startedAs", REVERSE)
                    .queryParam("field", (Object[]) fields)
                    .build())
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> reverseOverTheApi(TestRunId run, String owner, String body) {
    return as(HttpMethod.POST, REVERSALS, run, bearers.get(owner), body);
  }

  private AutraJson.JsonObject apiReversalByKey(
      TestRunId run, String owner, String bank, String businessKey) {
    var listed =
        object(as(HttpMethod.GET, REVERSALS + "?accountUuid=" + bank, run, bearers.get(owner), ""));
    for (AutraJson item : ((AutraJson.JsonArray) listed.member("items")).elements()) {
      var reversal = (AutraJson.JsonObject) item;
      if (reversal.text("businessKey").filter(businessKey::equals).isPresent()) {
        String id = reversal.text("id").orElseThrow();
        return object(as(HttpMethod.GET, REVERSALS + "/" + id, run, bearers.get(owner), ""));
      }
    }
    throw new AssertionError("no reversal under " + businessKey + " in " + listed);
  }

  private static String acceptedId(ResponseEntity<String> answer) {
    var accepted = object(answer);
    assertThat(accepted.text("status")).contains("ACCEPTED");
    return accepted.text("id").orElseThrow();
  }

  private String written(TestRunId run, String merchantId, Map<String, Object> action) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("testRunId", run.value());
    rule.put("priority", 10);
    rule.put("match", Map.of("operation", REVERSE, "merchantId", merchantId));
    rule.put("action", action);
    ResponseEntity<String> answer =
        http.post()
            .uri("/__simulator/autra/scenarios")
            .contentType(MediaType.APPLICATION_JSON)
            .body(rule)
            .retrieve()
            .onStatus(status -> true, (sent, received) -> {})
            .toEntity(String.class);
    assertThat(answer.getStatusCode().value()).as(answer.getBody()).isEqualTo(201);
    return AutraJsonReader.objectIn(String.valueOf(answer.getBody()))
        .orElseThrow()
        .text("scenarioId")
        .orElseThrow();
  }

  private void forget(TestRunId run, String scenarioId) {
    http.delete()
        .uri("/__simulator/autra/scenarios/" + scenarioId + "?testRunId=" + run.value())
        .retrieve()
        .toBodilessEntity();
  }

  private static Map<String, Object> settlingAs(String providerCode, long settlesAfterMs) {
    Map<String, Object> action = new LinkedHashMap<>();
    action.put("type", "PROCESSING_THEN_TERMINAL");
    action.put("providerCode", providerCode);
    action.put("settlesAfterMs", settlesAfterMs);
    return action;
  }

  private String theScreenOf(TestRunId run) {
    HttpResponse<String> screen =
        send(
            HttpRequest.newBuilder(
                    URI.create(
                        "http://localhost:" + port + THE_SCREEN + "?testRunId=" + run.value()))
                .GET()
                .build());
    assertThat(screen.statusCode()).isEqualTo(200);
    return screen.body();
  }

  private String idUnder(String businessKey) {
    return jdbc.sql(
            "select id from autra_banking_pix_reversal where test_run_id = ? and business_key = ?")
        .params(RUN.value(), businessKey)
        .query(String.class)
        .single();
  }

  private static String theReversalsOn(String screen) {
    int from = screen.indexOf("<h2>Pix Banking reversals</h2>");
    assertThat(from).as("the screen draws a reversal list").isNotNegative();
    return screen.substring(from, screen.indexOf("</section>", from));
  }

  private static List<String> theRowIdsOn(String screen) {
    Matcher row = A_ROW_ID.matcher(theReversalsOn(screen));
    List<String> ids = new ArrayList<>();
    while (row.find()) {
      ids.add(row.group(1));
    }
    return List.copyOf(ids);
  }

  private static String theRowOf(String screen, String address) {
    String list = theReversalsOn(screen);
    int from = list.indexOf("<h3 class=\"id\">" + address + "</h3>");
    assertThat(from).as("a row for " + address + " in " + list).isNotNegative();
    int next = list.indexOf("<h3 class=\"id\">", from + 1);
    return list.substring(from, next < 0 ? list.length() : next);
  }

  private static BigDecimal theBalanceShownFor(String screen, String accountId) {
    Matcher shown =
        Pattern.compile(
                "(?s)<span>"
                    + Pattern.quote(accountId)
                    + "</span>,\\s*<span>[^<]*</span>,\\s*<span>([^<]*)</span>\\s*<span>BRL</span>")
            .matcher(screen);
    assertThat(shown.find()).as("a balance for " + accountId).isTrue();
    return new BigDecimal(shown.group(1));
  }

  private static List<String> theAccountsChosenIn(String screen, String selectId) {
    Matcher select =
        Pattern.compile("(?s)<select id=\"" + Pattern.quote(selectId) + "\"[^>]*>(.*?)</select>")
            .matcher(screen);
    assertThat(select.find()).as("a select " + selectId).isTrue();
    Matcher chosen =
        Pattern.compile("<option value=\"([^\"]*)\"[^>]*\\sselected=\"selected\"")
            .matcher(select.group(1));
    List<String> accounts = new ArrayList<>();
    while (chosen.find()) {
      accounts.add(chosen.group(1));
    }
    return List.copyOf(accounts);
  }

  private static String theDatalistOn(String screen, String id) {
    Matcher list =
        Pattern.compile("(?s)<datalist id=\"" + Pattern.quote(id) + "\">(.*?)</datalist>")
            .matcher(screen);
    assertThat(list.find()).as("a datalist " + id).isTrue();
    return list.group(1);
  }

  private static Map<String, String> theChargeForm(String accountId, String amount) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("provider", "autra");
    form.put("testRunId", RUN.value());
    form.put("startedAs", "POST " + CHARGES);
    form.put("returnTo", THE_SCREEN);
    form.put("accountId", accountId);
    form.put("field.pixKey", "not-a-registered-key");
    form.put("field.amount", amount);
    form.put("field.idempotencyKey", "ABCDEFGHIJKLMNOPQRSTUVWXYZ");
    return form;
  }

  private static String theInputOn(String screen, String id) {
    Matcher input =
        Pattern.compile("<input\\s+id=\"" + Pattern.quote(id) + "\"[^>]*>").matcher(screen);
    assertThat(input.find()).as("an input " + id).isTrue();
    return input.group();
  }

  private static String theRefusalOn(String screen) {
    Matcher drawn = A_REFUSAL.matcher(screen);
    assertThat(drawn.find()).as("a refusal on the screen").isTrue();
    return drawn.group(1).strip().replace("&quot;", "\"");
  }

  private BigDecimal balanceOf(TestRunId run, String owner) {
    return new BigDecimal(
        AutraJsonReader.objectIn(
                http.get()
                    .uri(
                        "/__simulator/autra/accounts/"
                            + owner
                            + "/balance?testRunId="
                            + run.value())
                    .retrieve()
                    .body(String.class))
            .orElseThrow()
            .number("balance")
            .orElseThrow());
  }

  private static String chargeAddress(String owner, String bank, String id) {
    return "pix-banking:charge:" + encoded(owner) + ":" + encoded(bank) + ":" + encoded(id);
  }

  private static String reversalAddress(String owner, String bank, String id) {
    return "pix-banking:reversal:" + encoded(owner) + ":" + encoded(bank) + ":" + encoded(id);
  }

  private static String encoded(String part) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(part.getBytes(StandardCharsets.UTF_8));
  }

  private ResponseEntity<String> as(
      HttpMethod method, String path, TestRunId run, String bearer, String body) {
    return http.method(method)
        .uri(path)
        .header(TestRunHeader.NAME, run.value())
        .headers(headers -> headers.setBearerAuth(bearer))
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private static AutraJson.JsonObject object(ResponseEntity<String> response) {
    assertThat(response.getStatusCode().value())
        .as(String.valueOf(response.getBody()))
        .isEqualTo(200);
    return AutraJsonReader.objectIn(String.valueOf(response.getBody())).orElseThrow();
  }

  private String pixKeyOf(TestRunId run, String bank, String bearer) {
    return object(
            as(
                HttpMethod.POST,
                "/v1/banking/accounts/" + bank + "/pix-keys",
                run,
                bearer,
                "{\"type\":\"EVP\"}"))
        .text("value")
        .orElseThrow();
  }

  private void configure(TestRunId run, List<Map<String, Object>> accounts) {
    http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                run.value(),
                "clock",
                Map.of("fixedNow", NOW.toString()),
                "accounts",
                accounts))
        .retrieve()
        .toBodilessEntity();
  }

  private static Map<String, Object> account(String owner, String bank) {
    return Map.of(
        "accountId",
        owner,
        "configuration",
        Map.of(
            "clientId",
            "reversal-screen-" + owner,
            "clientSecret",
            "synthetic-reversal-screen-secret",
            "bankingAccountUuid",
            bank,
            "tenantId",
            bank,
            "documentId",
            AutraBankingOwners.documentOf(bank),
            "ownerId",
            "owner-0001"));
  }

  private String token(TestRunId run, String owner) {
    return object(
            http.post()
                .uri("/v1/oauth/token?grant_type=client_credentials")
                .header(TestRunHeader.NAME, run.value())
                .header(
                    "Authorization",
                    AutraWire.basic("reversal-screen-" + owner, "synthetic-reversal-screen-secret"))
                .retrieve()
                .toEntity(String.class))
        .text("accessToken")
        .orElseThrow();
  }

  private void reset(TestRunId run) {
    http.post()
        .uri("/__simulator/autra/reset")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", run.value(), "scope", "TEST_RUN"))
        .retrieve()
        .toBodilessEntity();
  }

  private static String where(HttpResponse<String> answered) {
    return answered.headers().firstValue("location").orElseThrow();
  }

  private String follow(HttpResponse<String> answered) {
    assertThat(answered.statusCode()).as(answered.body()).isEqualTo(302);
    return send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port).resolve(where(answered)))
            .GET()
            .build())
        .body();
  }

  private HttpResponse<String> post(String path, Map<String, String> form) {
    List<String> pairs = new ArrayList<>();
    form.forEach(
        (name, value) ->
            pairs.add(URLEncoder.encode(name, UTF_8) + "=" + URLEncoder.encode(value, UTF_8)));
    return send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(String.join("&", pairs)))
            .build());
  }

  private HttpResponse<String> send(HttpRequest request) {
    try {
      return wire.send(request, HttpResponse.BodyHandlers.ofString(UTF_8));
    } catch (IOException unreachable) {
      throw new UncheckedIOException(unreachable);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
