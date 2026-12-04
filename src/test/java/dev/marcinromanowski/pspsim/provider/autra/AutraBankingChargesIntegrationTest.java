package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectPage;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectQuery;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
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
  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private AutraProvider provider;
  @Autowired private FixedTimes clock;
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
                            BANK)),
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
                            OTHER_BANK)))))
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
