package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.journey.NoWorkingPayerAddressOnAScreen;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.audit.TheAccountARowNames;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.fault.FaultPlacement;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFaultKind;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangeQuery;
import dev.marcinromanowski.pspsim.kernel.money.OperationKind;
import dev.marcinromanowski.pspsim.kernel.scenario.NewScenarioRule;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioAction;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioMatch;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioStory;
import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeying;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectPage;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectQuery;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

class AutraBankingChargesIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-charge-it");
  private static final TestRunId OTHER = TestRunId.of("autra-charge-other-it");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String OTHER_BANK = "550e8400-e29b-41d4-a716-446655440001";
  private static final String KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  private static final String PATH = "/v1/banking/pix/charges/immediate";
  private static final String GET = "/v1/banking/pix/charges/";
  private static final String PAYER = "/autra/pix-banking/pay";
  private static final char NUL = 0;
  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private AutraProvider provider;
  @Autowired private FixedTimes clock;
  @Autowired private ScenarioRules scenarios;
  private RestClient http;
  private String bearer;
  private String pixKey;

  @BeforeEach
  void setup() {
    http = RestClient.create("http://localhost:" + port);
    configure(RUN);
    bearer = token(RUN, "owner");
    pixKey =
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + BANK + "/pix-keys",
                    RUN,
                    bearer,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow();
  }

  @AfterEach
  void resetRuns() {
    reset(RUN);
    reset(OTHER);
  }

  @Test
  void a_fixed_charge_with_trailing_zeros_replays_one_identity_and_captures_only_once() {
    String fixed = body("50.000", "86400", KEY).replace("}", ",\"allowChange\":false}");

    ResponseEntity<String> first = post(fixed);

    String id = object(first).text("id").orElseThrow();
    String chargeAddress = address("owner", BANK, id);
    assertThat(post(body("50.00", "86400", KEY)).getBody()).isEqualTo(first.getBody());
    assertThat(post(body("5e1", "86400", KEY).replace("}", ",\"allowChange\":false}")).getBody())
        .isEqualTo(first.getBody());
    assertThat(provider.state(RUN, chargeAddress).orElseThrow().ledger().operations()).isEmpty();

    URI payer = URI.create(object(first).text("qrCode").orElseThrow());
    String pay = payer.getRawPath() + "?" + payer.getRawQuery();
    assertThat(exchanged(HttpMethod.POST, pay).getStatusCode().value()).isEqualTo(200);
    assertThat(post(fixed).getBody()).isEqualTo(first.getBody());
    assertThat(post(body("50", "86400", KEY)).getBody()).isEqualTo(first.getBody());
    assertThat(object(request(HttpMethod.GET, GET + id, RUN, bearer, "")).text("status"))
        .contains("COMPLETED");
    assertThat(provider.objects(new ProviderObjectQuery(RUN, null, 10)))
        .isInstanceOfSatisfying(
            ProviderObjectPage.Listed.class,
            page ->
                assertThat(page.objects())
                    .singleElement()
                    .satisfies(
                        state -> assertThat(state.providerObjectId()).isEqualTo(chargeAddress)));
    assertThat(provider.state(RUN, chargeAddress).orElseThrow().ledger().operations())
        .extracting(operation -> operation.kind())
        .containsExactly(OperationKind.CAPTURE);
  }

  @Test
  void an_omitted_allow_change_replays_with_explicit_false() {
    ResponseEntity<String> first = post(body("20", "86400", KEY));

    ResponseEntity<String> replay =
        post(body("20.000", "86400", KEY).replace("}", ",\"allowChange\":false}"));

    object(first);
    assertThat(replay.getStatusCode().value()).isEqualTo(200);
    assertThat(replay.getBody()).isEqualTo(first.getBody());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "true|allowChange=true is not supported by this simulator.",
        "null|allowChange must be a boolean.",
        "0|allowChange must be a boolean.",
        "\"false\"|allowChange must be a boolean.",
        "[]|allowChange must be a boolean.",
        "{}|allowChange must be a boolean."
      })
  void an_unsupported_allow_change_creates_no_charge(String allowChange, String message) {
    String invalid =
        body("50.000", "86400", KEY).replace("}", ",\"allowChange\":" + allowChange + "}");

    ResponseEntity<String> refused = post(invalid);

    assertRefused(refused, 400, "BAD_REQUEST");
    assertThat(refused.getBody()).contains(message);
    assertThat(provider.objects(new ProviderObjectQuery(RUN, null, 10)))
        .isInstanceOfSatisfying(
            ProviderObjectPage.Listed.class, page -> assertThat(page.objects()).isEmpty());
    assertRefused(request(HttpMethod.GET, GET + KEY, RUN, bearer, ""), 404, "CHARGE_NOT_FOUND");
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.001", "1.001", "0.00100", "0", "-1", "\"50\"", "null"})
  void an_invalid_amount_is_not_rounded_into_a_charge(String amount) {
    String invalid = body(amount, "86400", KEY).replace("}", ",\"allowChange\":false}");

    ResponseEntity<String> refused = post(invalid);

    assertRefused(refused, 400, "INVALID_AMOUNT");
    assertThat(provider.objects(new ProviderObjectQuery(RUN, null, 10)))
        .isInstanceOfSatisfying(
            ProviderObjectPage.Listed.class, page -> assertThat(page.objects()).isEmpty());
    assertRefused(request(HttpMethod.GET, GET + KEY, RUN, bearer, ""), 404, "CHARGE_NOT_FOUND");
  }

  @Test
  void charge_replay_conflict_expiry_and_qr_webview_use_one_persisted_identity() {
    ResponseEntity<String> first = post(body("20.00", "60", KEY));
    var charge = object(first);
    String id = charge.text("id").orElseThrow();
    String address = address("owner", BANK, id);
    assertThat(charge.text("status")).contains("ACTIVE");
    assertThat(charge.text("txId")).contains(KEY);
    assertThat(provider.state(RUN, address)).isPresent();
    assertThat(provider.state(RUN, id)).isEmpty();
    assertThat(provider.state(RUN, KEY)).isEmpty();
    assertThat(provider.state(RUN, "pix-banking:charge:invalid")).isEmpty();
    assertThat(provider.state(RUN, address("foreign", BANK, id))).isEmpty();
    assertThat(provider.theObjectsItHoldsUnder(RUN, List.of(address, id, KEY, "pix-banking:bad")))
        .extracting(state -> state.providerObjectId())
        .containsExactly(address);
    assertThat(request(HttpMethod.GET, GET + id, RUN, bearer, "").getBody())
        .isEqualTo(first.getBody());
    assertThat(request(HttpMethod.GET, GET + KEY, RUN, bearer, "").getBody())
        .isEqualTo(first.getBody());
    assertThat(post(body("20", "60.0", KEY)).getBody()).isEqualTo(first.getBody());
    ResponseEntity<String> conflict = post(body("21", "60", KEY));
    assertThat(conflict.getStatusCode().value()).isEqualTo(409);
    assertThat(conflict.getBody()).contains("IDEMPOTENCY_CONFLICT");
    String qr = charge.text("qrCode").orElseThrow();
    URI page = URI.create(qr);
    String localPage = page.getRawPath() + "?" + page.getRawQuery();
    var opened =
        http.get()
            .uri(URI.create("http://localhost:" + port + localPage))
            .retrieve()
            .toEntity(String.class);
    assertThat(opened.getBody())
        .contains("Pix Banking", "ACTIVE", KEY, "BRL", "2026-12-04T10:01:00Z");
    assertThat(opened.getBody())
        .as(
            "the form posts the run and the charge in the query, where every route of this"
                + " simulator that records a payer page reads its run")
        .contains("action=\"" + localPage.replace("&", "&amp;") + "\"")
        .doesNotContain("name=\"testRunId\"")
        .doesNotContain("name=\"charge\"");
    assertThat(opened.getHeaders().getFirst("Cache-Control")).isEqualTo("no-store");
    assertThat(opened.getHeaders().getFirst("Content-Security-Policy"))
        .contains("default-src 'none'");
    clock.pin(RUN, NOW.plusSeconds(60));
    assertThat(object(request(HttpMethod.GET, GET + id, RUN, bearer, "")).text("status"))
        .contains("EXPIRED");
    assertThat(post(body("20", "60", KEY)).getBody()).isEqualTo(first.getBody());
    assertThat(
            http.get()
                .uri(URI.create("http://localhost:" + port + localPage))
                .retrieve()
                .body(String.class))
        .contains("EXPIRED");
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(1);
    assertThat(
            jdbc.sql("select verdict from autra_keyed_exchange where test_run_id = ? order by seq")
                .param(RUN.value())
                .query(String.class)
                .list())
        .containsExactly(
            "FIRST_REQUEST",
            "TRUE_IDEMPOTENT_REPLAY",
            "CONFLICTING_PAYLOAD",
            "TRUE_IDEMPOTENT_REPLAY");
    assertThat(
            jdbc.sql(
                    "select provider_object_id from simulator_audit_record where test_run_id = ? and path = ? and direction = 'OUTBOUND_RESPONSE' and http_status = 200")
                .params(RUN.value(), PATH)
                .query(String.class)
                .list())
        .containsOnly(address);
    assertThat(
            jdbc.sql("select body from autra_keyed_exchange where test_run_id = ? and seq = 0")
                .param(RUN.value())
                .query(String.class)
                .single())
        .contains("[redacted]")
        .doesNotContain(qr);
    reset(RUN);
    assertThat(provider.state(RUN, address)).isEmpty();
    assertThat(
            http.get()
                .uri(URI.create("http://localhost:" + port + localPage))
                .retrieve()
                .onStatus(status -> true, (sent, received) -> {})
                .toEntity(String.class)
                .getStatusCode()
                .value())
        .isEqualTo(404);
  }

  @Test
  void parallel_identical_requests_wait_and_return_one_original_answer() throws Exception {
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<ResponseEntity<String>>> pending = new ArrayList<>();
      for (int i = 0; i < 8; i++) {
        pending.add(workers.submit(() -> post(body("20", "1800", KEY))));
      }
      List<String> answers = new ArrayList<>();
      for (Future<ResponseEntity<String>> future : pending) {
        ResponseEntity<String> response = future.get(15, TimeUnit.SECONDS);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        answers.add(response.getBody());
      }
      assertThat(answers).containsOnly(answers.getFirst());
    }
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(1);
    assertThat(
            jdbc.sql("select verdict from autra_keyed_exchange where test_run_id = ? order by seq")
                .param(RUN.value())
                .query(String.class)
                .list())
        .containsExactly(
            "FIRST_REQUEST",
            "TRUE_IDEMPOTENT_REPLAY",
            "TRUE_IDEMPOTENT_REPLAY",
            "TRUE_IDEMPOTENT_REPLAY",
            "TRUE_IDEMPOTENT_REPLAY",
            "TRUE_IDEMPOTENT_REPLAY",
            "TRUE_IDEMPOTENT_REPLAY",
            "TRUE_IDEMPOTENT_REPLAY");
  }

  @Test
  void account_and_run_scopes_are_isolated_and_foreign_get_matches_missing() {
    var first = object(post(body("20", "1800", KEY)));
    String otherBearer = token(RUN, "other");
    ResponseEntity<String> foreign =
        request(HttpMethod.GET, GET + first.text("id").orElseThrow(), RUN, otherBearer, "");
    ResponseEntity<String> missing = request(HttpMethod.GET, GET + "missing", RUN, otherBearer, "");
    assertThat(foreign.getStatusCode()).isEqualTo(missing.getStatusCode());
    assertThat(foreign.getBody()).isEqualTo(missing.getBody()).contains("CHARGE_NOT_FOUND");
    assertThat(post(body("20", "1800", KEY).replace(pixKey, "foreign-key")).getStatusCode().value())
        .isEqualTo(400);
    assertThat(
            request(HttpMethod.POST, PATH, RUN, otherBearer, body("20", "1800", KEY))
                .getStatusCode()
                .value())
        .isEqualTo(404);
    String otherKey =
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + OTHER_BANK + "/pix-keys",
                    RUN,
                    otherBearer,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow();
    assertThat(
            request(
                    HttpMethod.POST,
                    PATH,
                    RUN,
                    otherBearer,
                    body("20", "1800", KEY).replace(BANK, OTHER_BANK).replace(pixKey, otherKey))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    configure(OTHER);
    String elsewhereBearer = token(OTHER, "owner");
    String elsewhereKey =
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + BANK + "/pix-keys",
                    OTHER,
                    elsewhereBearer,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow();
    assertThat(
            request(
                    HttpMethod.POST,
                    PATH,
                    OTHER,
                    elsewhereBearer,
                    body("20", "1800", KEY).replace(pixKey, elsewhereKey))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    assertThat(provider.state(OTHER, address("owner", BANK, first.text("id").orElseThrow())))
        .isEmpty();
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(2);
    assertThat(count(OTHER, "autra_banking_pix_charge")).isEqualTo(1);
  }

  @Test
  void default_expiration_replays_the_explicit_default_and_bad_requests_create_no_rows() {
    String implicit = body("20", "86400", KEY).replace(",\"expirationSeconds\":86400", "");
    var first = post(implicit);
    assertThat(first.getStatusCode().value()).isEqualTo(200);
    assertThat(post(body("20.00", "86400", KEY)).getBody()).isEqualTo(first.getBody());
    for (String invalid :
        List.of(
            "{}",
            "[]",
            body("\"20\"", "1800", KEY),
            body("20", "0", KEY),
            body("20", "1800", "short"),
            body("20", "1800", KEY).replace("}", ",\"payerName\":\"Test\"}"))) {
      assertThat(post(invalid).getStatusCode().value()).isEqualTo(400);
    }
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(1);
    assertThat(
            request(HttpMethod.POST, PATH, RUN, "invalid", body("20", "1800", KEY))
                .getStatusCode()
                .value())
        .isEqualTo(401);
  }

  @Test
  void a_nul_character_in_charge_text_is_refused_before_postgresql_sees_it() {
    String nul = "a\\u0000b";
    String valid = body("20", "1800", KEY);
    assertRefused(post(valid.replace(BANK, nul)), 404, "ACCOUNT_NOT_FOUND");
    assertRefused(post(valid.replace(pixKey, nul)), 400, "INVALID_PIX_KEY");
    assertRefused(post(valid.replace(KEY, nul)), 400, "INVALID_IDEMPOTENCY_KEY");
    assertThat(count(RUN, "autra_banking_pix_charge")).isZero();
  }

  @Test
  void the_container_refuses_a_nul_in_the_charge_path_before_the_app_reads_it() {
    ResponseEntity<String> refused = exchanged(HttpMethod.GET, GET + "a%00b");
    assertThat(refused.getStatusCode().value()).isEqualTo(400);
    assertThat(refused.getBody()).doesNotContain("\"errors\"");
  }

  @Test
  void a_payer_address_with_a_nul_segment_names_no_charge() {
    String id = object(post(body("20", "1800", KEY))).text("id").orElseThrow();
    for (String address :
        List.of(
            address("own" + NUL + "er", BANK, id),
            address("owner", BANK + NUL, id),
            address("owner", BANK, id + NUL))) {
      String query = "?testRunId=" + RUN.value() + "&charge=" + address;
      assertThat(exchanged(HttpMethod.GET, PAYER + query).getStatusCode().value())
          .as(address)
          .isEqualTo(404);
      assertRefused(exchanged(HttpMethod.POST, PAYER + query), 404, "CHARGE_NOT_FOUND");
    }
    assertThat(object(request(HttpMethod.GET, GET + id, RUN, bearer, "")).text("status"))
        .contains("ACTIVE");
  }

  @Test
  void a_payer_address_whose_owner_no_account_could_have_names_no_charge() {
    String id = object(post(body("20", "1800", KEY))).text("id").orElseThrow();
    String address =
        address("a".repeat(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS + 1), BANK, id);
    String query = "?testRunId=" + RUN.value() + "&charge=" + address;
    assertThat(exchanged(HttpMethod.GET, PAYER + query).getStatusCode().value()).isEqualTo(404);
    assertRefused(exchanged(HttpMethod.POST, PAYER + query), 404, "CHARGE_NOT_FOUND");
    assertThat(object(request(HttpMethod.GET, GET + id, RUN, bearer, "")).text("status"))
        .contains("ACTIVE");
    assertThat(
            jdbc.sql(
                    "select direction, resolution_rule from simulator_audit_record where test_run_id = ? and path = ? order by seq desc limit 2")
                .params(RUN.value(), PAYER)
                .query((row, at) -> row.getString(1) + " " + row.getString(2))
                .list())
        .containsExactly("OUTBOUND_RESPONSE null", "INBOUND_REQUEST null");
  }

  @Test
  void a_malformed_payer_run_names_no_charge_and_its_payment_is_audited_under_the_unknown_run() {
    String id = object(post(body("20", "1800", KEY))).text("id").orElseThrow();
    String address = address("owner", BANK, id);
    int inboundBefore = payerAudit(TestRunId.UNKNOWN, "INBOUND_REQUEST");
    int outboundBefore = payerAudit(TestRunId.UNKNOWN, "OUTBOUND_RESPONSE");
    for (String run : List.of("a%00b", "a%20b")) {
      String query = "?testRunId=" + run + "&charge=" + address;
      ResponseEntity<String> page = exchanged(HttpMethod.GET, PAYER + query);
      assertThat(page.getStatusCode().value()).as(run).isEqualTo(404);
      assertThat(page.getBody()).as(run).contains("Charge not found");
      assertRefused(exchanged(HttpMethod.POST, PAYER + query), 404, "CHARGE_NOT_FOUND");
    }
    assertThat(payerAudit(TestRunId.UNKNOWN, "INBOUND_REQUEST") - inboundBefore).isEqualTo(2);
    assertThat(payerAudit(TestRunId.UNKNOWN, "OUTBOUND_RESPONSE") - outboundBefore).isEqualTo(2);
    assertThat(
            jdbc.sql(
                    "select http_status from simulator_audit_record where test_run_id = ? and path = ? and direction = 'OUTBOUND_RESPONSE' order by seq desc limit 2")
                .params(TestRunId.UNKNOWN.value(), PAYER)
                .query(Integer.class)
                .list())
        .containsExactly(404, 404);
    assertThat(
            jdbc.sql(
                    "select resolution_rule from simulator_audit_record where test_run_id = ? and path = ? order by seq desc limit 4")
                .params(TestRunId.UNKNOWN.value(), PAYER)
                .query(String.class)
                .list())
        .hasSize(4)
        .containsOnlyNulls();
    assertThat(payerAudit(RUN, "INBOUND_REQUEST")).isZero();
    assertThat(payerAudit(RUN, "OUTBOUND_RESPONSE")).isZero();
    assertThat(object(request(HttpMethod.GET, GET + id, RUN, bearer, "")).text("status"))
        .contains("ACTIVE");
  }

  private int payerAudit(TestRunId run, String direction) {
    return jdbc.sql(
            "select count(*) from simulator_audit_record where test_run_id = ? and path = ? and direction = ?")
        .params(run.value(), PAYER, direction)
        .query(Integer.class)
        .single();
  }

  private static void assertRefused(ResponseEntity<String> refused, int status, String code) {
    assertThat(refused.getStatusCode().value()).as(refused.getBody()).isEqualTo(status);
    assertThat(refused.getBody()).contains(code);
  }

  private ResponseEntity<String> exchanged(HttpMethod method, String path) {
    return http.method(method)
        .uri(URI.create("http://localhost:" + port + path))
        .header(TestRunHeader.NAME, RUN.value())
        .headers(headers -> headers.setBearerAuth(bearer))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  @Test
  void mixed_pagination_keeps_charge_positions_and_returns_no_native_id_aliases() {
    String first = object(post(body("20", "1800", KEY))).text("id").orElseThrow();
    jdbc.sql(
            """
        insert into autra_pix_payment (test_run_id, pix_id, account_id, document_id, amount,
            currency, native_status, qr_code, slug, muid, expires_at, origin, created_at, updated_at)
        values (?, 'aabbccddeeff00112233445566778899', 'owner', '12345678000190', '10', 'BRL',
            'PENDING', 'synthetic-qr', 'slug', 'muid', '2026-12-05T10:00:00Z', 'PROVIDER_API',
            '2026-12-04T10:00:00Z', '2026-12-04T10:00:00Z')
        """)
        .param(RUN.value())
        .update();
    String second =
        object(post(body("30", "1800", "ZBCDEFGHIJKLMNOPQRSTUVWXYZ"))).text("id").orElseThrow();
    var page1 = (ProviderObjectPage.Listed) provider.objects(new ProviderObjectQuery(RUN, null, 2));
    assertThat(page1.objects())
        .extracting(state -> state.providerObjectId())
        .containsExactly(address("owner", BANK, second), "aabbccddeeff00112233445566778899");
    var page2 =
        (ProviderObjectPage.Listed)
            provider.objects(new ProviderObjectQuery(RUN, page1.cursorToCarryOnFrom(2), 2));
    assertThat(page2.objects())
        .extracting(state -> state.providerObjectId())
        .containsExactly(address("owner", BANK, first));
    assertThat(page2.cursorToCarryOnFrom(2)).isNull();
    assertThat(provider.objects(new ProviderObjectQuery(RUN, address("owner", BANK, second), 2)))
        .isInstanceOf(ProviderObjectPage.Listed.class);
  }

  private int count(TestRunId run, String table) {
    return jdbc.sql("select count(*) from " + table + " where test_run_id = ?")
        .param(run.value())
        .query(Integer.class)
        .single();
  }

  private static String address(String owner, String account, String id) {
    return "pix-banking:charge:" + encoded(owner) + ":" + encoded(account) + ":" + encoded(id);
  }

  @Test
  void control_and_ui_create_banking_charges_without_an_acquiring_merchant() {
    var created =
        http.post()
            .uri(
                builder ->
                    builder
                        .path("/__simulator/autra/originations")
                        .queryParam("testRunId", RUN.value())
                        .queryParam("accountId", "owner")
                        .queryParam("startedAs", "POST " + PATH)
                        .queryParam(
                            "field",
                            "pixKey=" + pixKey,
                            "amount=20",
                            "idempotencyKey=" + KEY,
                            "expirationSeconds=60")
                        .build())
            .retrieve()
            .toEntity(String.class);
    assertThat(created.getStatusCode().value()).isEqualTo(201);
    String address =
        AutraJsonReader.objectIn(String.valueOf(created.getBody()))
            .orElseThrow()
            .text("providerObjectId")
            .orElseThrow();
    assertThat(provider.state(RUN, address))
        .get()
        .satisfies(
            state -> {
              assertThat(state.origin()).isEqualTo(ObjectOrigin.CONTROL_API);
              assertThat(state.relatedObjects())
                  .containsEntry("accountUuid", BANK)
                  .containsEntry("expiresAt", NOW.plusSeconds(60).toString());
            });
    assertThat(post(body("20", "60", KEY)).getBody())
        .isEqualTo(request(HttpMethod.GET, GET + KEY, RUN, bearer, "").getBody());
    String screen =
        http.get()
            .uri("/ui/x/autra/pix-banking?provider=autra&testRunId=" + RUN.value())
            .retrieve()
            .body(String.class);
    assertThat(screen)
        .contains("Start a Pix Banking charge", address, "field.pixKey", "field.idempotencyKey")
        .doesNotContain("/autra/pix-banking/pay");
    NoWorkingPayerAddressOnAScreen.refuseAnAddressOfAPayerPageOn(
        "/ui/x/autra/pix-banking?provider=autra&testRunId=" + RUN.value(), screen);
    var form = new LinkedMultiValueMap<String, String>();
    form.add("provider", "autra");
    form.add("testRunId", RUN.value());
    form.add("accountId", "owner");
    form.add("startedAs", "POST " + PATH);
    form.add("returnTo", "/ui/x/autra/pix-banking");
    form.add("field.pixKey", pixKey);
    form.add("field.amount", "30");
    form.add("field.idempotencyKey", "ZBCDEFGHIJKLMNOPQRSTUVWXYZ");
    http.post()
        .uri("/ui/objects/start")
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(form)
        .retrieve()
        .toBodilessEntity();
    var ui = object(request(HttpMethod.GET, GET + "ZBCDEFGHIJKLMNOPQRSTUVWXYZ", RUN, bearer, ""));
    assertThat(provider.state(RUN, address("owner", BANK, ui.text("id").orElseThrow())))
        .get()
        .satisfies(state -> assertThat(state.origin()).isEqualTo(ObjectOrigin.UI));
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(2);
    assertThat(count(RUN, "autra_acquiring_session")).isZero();
  }

  @Test
  void a_response_lost_after_creation_can_be_recovered_by_get_and_original_replay() {
    var rule =
        scenarios.add(
            new NewScenarioRule(
                AutraIdentity.AUTRA,
                RUN,
                10,
                ScenarioMatch.anyRequest().naming("POST " + PATH),
                new ScenarioAction.TransportFaultAlways(new TransportFault.ServerError(502)),
                null));
    assertThat(post(body("20", "60", KEY)).getStatusCode().value()).isEqualTo(502);
    assertThat(provider.keyedExchanges(new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10)).exchanges())
        .singleElement()
        .satisfies(
            exchange ->
                assertThat(exchange.requests())
                    .singleElement()
                    .satisfies(
                        attempt -> {
                          assertThat(attempt.transportFault().kind())
                              .isEqualTo(TransportFaultKind.SERVER_ERROR);
                          assertThat(attempt.transportFault().placement())
                              .isEqualTo(FaultPlacement.AFTER_THE_OPERATION);
                        }));
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(1);
    assertThat(post(body("20", "60", KEY)).getStatusCode().value()).isEqualTo(502);
    var found = request(HttpMethod.GET, GET + KEY, RUN, bearer, "");
    assertThat(object(found).text("status")).contains("ACTIVE");
    scenarios.remove(AutraIdentity.AUTRA, RUN, rule.scenarioId());
    clock.pin(RUN, NOW.plusSeconds(60));
    assertThat(post(body("20.00", "60", KEY)).getBody()).isEqualTo(found.getBody());
    assertThat(object(request(HttpMethod.GET, GET + KEY, RUN, bearer, "")).text("status"))
        .contains("EXPIRED");
    assertThat(
            jdbc.sql(
                    "select fault_kind from autra_keyed_exchange where test_run_id = ? order by arrival limit 1")
                .param(RUN.value())
                .query(String.class)
                .single())
        .isEqualTo("SERVER_ERROR");
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(1);
  }

  @Test
  void a_flow_story_survives_preemption_and_spans_creation_and_reads() {
    var before =
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            10,
            ScenarioMatch.anyRequest().naming("POST " + PATH),
            new ScenarioAction.TransportFaultInsteadOfOperation(
                new TransportFault.ServerError(503)),
            new ScenarioStory(
                "banking-story", StoryKeying.FLOW, ScenarioStory.INITIAL_STATE, "retry"));
    scenarios.add(before);
    scenarios.add(
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            10,
            before.match(),
            new ScenarioAction.FixedSuccess(),
            new ScenarioStory("banking-story", StoryKeying.FLOW, "retry", "created")));
    scenarios.add(
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            10,
            ScenarioMatch.anyRequest().naming("GET " + AutraPixBanking.CHARGE_PATH),
            new ScenarioAction.TransportFaultAlways(new TransportFault.ServerError(502)),
            new ScenarioStory("banking-story", StoryKeying.FLOW, "created", "read")));
    assertThat(post(body("0", "60", KEY)).getStatusCode().value()).isEqualTo(400);
    assertThat(post(body("20", "60", KEY)).getStatusCode().value()).isEqualTo(503);
    assertThat(count(RUN, "autra_banking_pix_charge")).isZero();
    assertThat(count(RUN, "autra_keyed_exchange")).isZero();
    assertThat(post(body("20", "60", "ZBCDEFGHIJKLMNOPQRSTUVWXYZ")).getStatusCode().value())
        .isEqualTo(503);
    object(post(body("20", "60", KEY)));
    scenarios.add(
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            100,
            ScenarioMatch.anyRequest().naming("POST " + PATH),
            new ScenarioAction.TransportFaultInsteadOfOperation(
                new TransportFault.ServerError(503)),
            null));
    assertThat(post(body("21", "60", KEY)).getStatusCode().value()).isEqualTo(409);
    assertThat(post(body("20", "60", KEY)).getStatusCode().value()).isEqualTo(503);
    assertThat(request(HttpMethod.GET, GET + KEY, RUN, bearer, "").getStatusCode().value())
        .isEqualTo(502);
    object(request(HttpMethod.GET, GET + KEY, RUN, bearer, ""));
    assertThat(count(RUN, "autra_banking_pix_charge")).isEqualTo(1);
  }

  @Test
  void charge_scenarios_reject_acquiring_codes_and_processing_but_preserve_acquiring() {
    for (var operation :
        AutraPixBanking.operations().stream()
            .filter(declared -> !declared.name().equals("POST " + AutraPixBanking.REVERSALS_PATH))
            .toList()) {
      var rule =
          new NewScenarioRule(
              AutraIdentity.AUTRA,
              RUN,
              10,
              ScenarioMatch.anyRequest().naming(operation.name()),
              new ScenarioAction.TerminalFailure("AUTHORIZER_REJECTED"),
              null);
      assertThat(provider.vocabulary().refusals(rule)).isNotEmpty();
      assertThat(provider.vocabulary().theCodesOf(operation.name()).admits("AUTHORIZER_REJECTED"))
          .isFalse();
    }
    var old =
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            10,
            ScenarioMatch.anyRequest().naming(AutraOperations.PRE_AUTHORIZATION),
            new ScenarioAction.TerminalFailure("AUTHORIZER_REJECTED"),
            null);
    assertThat(provider.vocabulary().refusals(old)).isEmpty();
    var processing =
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            10,
            ScenarioMatch.anyRequest().naming("POST " + PATH),
            new ScenarioAction.ProcessingThenTerminal(
                Duration.ofSeconds(1), "AUTHORIZER_REJECTED", null),
            null);
    assertThat(provider.vocabulary().refusals(processing)).isNotEmpty();
    scenarios.add(
        new NewScenarioRule(
            AutraIdentity.AUTRA,
            RUN,
            100,
            ScenarioMatch.anyRequest(),
            new ScenarioAction.TerminalFailure("AUTHORIZER_REJECTED"),
            null));
    object(post(body("20", "60", KEY)));
  }

  private static String encoded(String part) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(part.getBytes(StandardCharsets.UTF_8));
  }

  private String body(String amount, String expiration, String key) {
    return "{\"accountUuid\":\""
        + BANK
        + "\",\"pixKey\":\""
        + pixKey
        + "\",\"amount\":"
        + amount
        + ",\"expirationSeconds\":"
        + expiration
        + ",\"idempotencyKey\":\""
        + key
        + "\"}";
  }

  private ResponseEntity<String> post(String body) {
    return request(HttpMethod.POST, PATH, RUN, bearer, body);
  }

  private ResponseEntity<String> request(
      HttpMethod method, String path, TestRunId run, String token, String body) {
    return http.method(method)
        .uri(path)
        .header(TestRunHeader.NAME, run.value())
        .headers(headers -> headers.setBearerAuth(token))
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private static AutraJson.JsonObject object(ResponseEntity<String> response) {
    assertThat(response.getStatusCode().value()).isEqualTo(200);
    return AutraJsonReader.objectIn(String.valueOf(response.getBody())).orElseThrow();
  }

  private void configure(TestRunId run) {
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
                List.of(
                    Map.of(
                        "accountId",
                        "owner",
                        "configuration",
                        Map.of(
                            "clientId",
                            "charge-owner",
                            "clientSecret",
                            "synthetic-charge-secret",
                            "bankingAccountUuid",
                            BANK,
                            "tenantId",
                            BANK,
                            "documentId",
                            AutraBankingOwners.documentOf(BANK),
                            "ownerId",
                            "owner-0001")),
                    Map.of(
                        "accountId",
                        "other",
                        "configuration",
                        Map.of(
                            "clientId",
                            "charge-other",
                            "clientSecret",
                            "synthetic-charge-secret",
                            "bankingAccountUuid",
                            OTHER_BANK,
                            "tenantId",
                            OTHER_BANK,
                            "documentId",
                            AutraBankingOwners.documentOf(OTHER_BANK),
                            "ownerId",
                            "owner-0001")))))
        .retrieve()
        .toBodilessEntity();
  }

  private String token(TestRunId run, String owner) {
    return object(
            http.post()
                .uri("/v1/oauth/token?grant_type=client_credentials")
                .header(TestRunHeader.NAME, run.value())
                .header(
                    "Authorization", AutraWire.basic("charge-" + owner, "synthetic-charge-secret"))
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
}
