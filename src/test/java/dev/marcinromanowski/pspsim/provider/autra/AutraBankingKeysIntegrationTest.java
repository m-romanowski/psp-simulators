package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.credentials.ProviderConfigurationPlan;
import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfiguration;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurationRejectedException;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

class AutraBankingKeysIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-banking-keys-it");
  private static final TestRunId OTHER = TestRunId.of("autra-banking-keys-other-it");
  private static final String ACCOUNT = "merchant";
  private static final String CLIENT = "synthetic-keys-client";
  private static final String SECRET = "synthetic-keys-secret";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String ANOTHER_BANK = "00000000-0000-0000-0000-000000000001";
  private static final String ANOTHER_TENANT = "00000000-0000-0000-0000-000000000002";
  private static final Instant NOW = Instant.parse("2026-12-03T10:00:00.123456789Z");
  private static final String EVP = "{\"type\":\"EVP\"}";
  private static final int PARALLEL_KEYS = 8;

  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock clock;
  @Autowired private AutraProvider provider;
  @Autowired private AutraMerchants merchants;
  @Autowired private UnitOfWork units;
  private RestClient http;

  @BeforeEach
  void configureBanking() {
    http = RestClient.create("http://localhost:" + port);
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);
  }

  @AfterEach
  void clearRuntime() {
    reset(RUN, "TEST_RUN");
    reset(OTHER, "TEST_RUN");
  }

  @Test
  void the_setup_flow_lists_and_creates_multiple_persisted_active_keys_without_acquiring_state() {
    Instant configuredNow = clock.now(RUN);
    String bearer = token(RUN);
    assertThat(items(request(HttpMethod.GET, BANK, RUN, bearer, ""))).isEmpty();

    AutraJson.JsonObject first = object(request(HttpMethod.POST, BANK, RUN, bearer, EVP));
    AutraJson.JsonObject second = object(request(HttpMethod.POST, BANK, RUN, bearer, EVP));

    assertThat(first.members().keySet())
        .containsExactlyInAnyOrder("type", "value", "status", "accountId", "createdAt");
    assertThat(first.text("type")).contains("EVP");
    assertThat(first.text("status")).contains("ACTIVE");
    assertThat(first.text("accountId")).contains(BANK);
    assertThat(first.text("createdAt")).contains(configuredNow.toString());
    assertThat(first.text("value").orElseThrow())
        .matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    assertThat(second.text("value")).isNotEqualTo(first.text("value"));
    assertThat(items(request(HttpMethod.GET, BANK, RUN, bearer, "")))
        .containsExactlyInAnyOrder(first, second);
    assertThat(
            jdbc.sql(
                    "select created_at from autra_banking_pix_key where test_run_id = ? and value = ?")
                .params(RUN.value(), first.text("value").orElseThrow())
                .query((rs, row) -> rs.getTimestamp("created_at").toInstant())
                .single())
        .isEqualTo(configuredNow);
    for (String table :
        List.of(
            "autra_acquiring_session",
            "autra_payment",
            "autra_pix_payment",
            "autra_keyed_exchange")) {
      assertThat(
              jdbc.sql("select count(*) from " + table + " where test_run_id = ?")
                  .param(RUN.value())
                  .query(Integer.class)
                  .single())
          .as(table)
          .isZero();
    }
    assertThat(
            jdbc.sql(
                    "select count(*) from simulator_audit_record where test_run_id = ? and account_id = ? and direction = 'OUTBOUND_RESPONSE' and path like '%/pix-keys' and http_status = 200")
                .params(RUN.value(), ACCOUNT)
                .query(Integer.class)
                .single())
        .isEqualTo(4);
    assertThat(
            jdbc.sql(
                    "select count(*) from simulator_audit_record where test_run_id = ? and direction = 'OUTBOUND_RESPONSE' and path like '%/pix-keys' and provider_object_id is not null")
                .param(RUN.value())
                .query(Integer.class)
                .single())
        .isZero();
  }

  @Test
  void foreign_missing_and_acquiring_only_accounts_have_the_same_ownership_refusal() {
    Map<String, String> foreign =
        Map.of(
            "clientId",
            "synthetic-foreign",
            "clientSecret",
            SECRET,
            "bankingAccountUuid",
            ANOTHER_BANK,
            "tenantId",
            ANOTHER_TENANT,
            "documentId",
            AutraBankingOwners.documentOf(ANOTHER_BANK),
            "ownerId",
            "owner-0001");
    Map<String, String> acquiring =
        Map.of(
            "clientId",
            "synthetic-acquiring",
            "clientSecret",
            SECRET,
            "documentId",
            "25055662000190");
    assertThat(
            configure(RUN, List.of(account("foreign", foreign), account("acquiring", acquiring)))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    String bearer = token(RUN);
    String acquiringBearer = token(RUN, "synthetic-acquiring");
    for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST)) {
      ResponseEntity<String> missing = request(method, "not-an-account", RUN, bearer, EVP);
      assertThat(missing.getStatusCode().value()).isEqualTo(404);
      assertThat(missing.getBody()).contains("ACCOUNT_NOT_FOUND");
      assertThat(request(method, ANOTHER_BANK, RUN, bearer, EVP).getBody())
          .isEqualTo(missing.getBody());
      assertThat(request(method, BANK, RUN, acquiringBearer, EVP).getBody())
          .isEqualTo(missing.getBody());
    }
    assertThat(
            items(request(HttpMethod.GET, ANOTHER_BANK, RUN, token(RUN, "synthetic-foreign"), "")))
        .isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "not-issued"})
  void missing_and_invalid_bearers_are_refused_before_ownership_or_body_validation(String bearer) {
    for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST)) {
      ResponseEntity<String> refused = request(method, "foreign", RUN, bearer, "{");
      assertThat(refused.getStatusCode().value()).isEqualTo(401);
      assertThat(refused.getBody())
          .doesNotContain("code", "ACCOUNT_NOT_FOUND", "transactionalToken");
    }
  }

  @Test
  void expired_and_cross_run_bearers_cannot_create_keys() {
    String bearer = token(RUN);
    configure(OTHER, List.of(account(ACCOUNT, banking(BANK, TENANT))));
    assertThat(request(HttpMethod.POST, BANK, OTHER, bearer, EVP).getStatusCode().value())
        .isEqualTo(401);
    http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                RUN.value(),
                "clock",
                Map.of("fixedNow", NOW.plusSeconds(3600).toString())))
        .retrieve()
        .toBodilessEntity();
    assertThat(request(HttpMethod.POST, BANK, RUN, bearer, EVP).getStatusCode().value())
        .isEqualTo(401);
    assertThat(countKeys(RUN)).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{",
        "[]",
        "{\"type\":\"CPF\"}",
        "{\"type\":\"EVP\",\"deviceId\":\"device\"}",
        "{\"type\":\"EVP\",\"value\":\"chosen\"}",
        "{\"type\":\"EV\\u0000P\"}"
      })
  void refused_key_requests_leave_no_runtime(String body) {
    assertThat(request(HttpMethod.POST, BANK, RUN, token(RUN), body).getStatusCode().value())
        .isEqualTo(400);
    assertThat(countKeys(RUN)).isZero();
  }

  @Test
  void the_container_refuses_a_nul_in_the_account_path_before_the_app_reads_it() {
    String bearer = token(RUN);
    for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST)) {
      ResponseEntity<String> refused =
          http.method(method)
              .uri(URI.create("http://localhost:" + port + "/v1/banking/accounts/a%00b/pix-keys"))
              .header(TestRunHeader.NAME, RUN.value())
              .headers(headers -> headers.setBearerAuth(bearer))
              .contentType(MediaType.APPLICATION_JSON)
              .body(EVP)
              .retrieve()
              .onStatus(status -> true, (sent, received) -> {})
              .toEntity(String.class);
      assertThat(refused.getStatusCode().value()).as(method.name()).isEqualTo(400);
      assertThat(refused.getBody()).as(method.name()).doesNotContain("\"errors\"");
    }
    assertThat(countKeys(RUN)).isZero();
  }

  @Test
  void identical_credentials_and_account_ids_in_different_runs_keep_keys_and_resets_independent() {
    configure(OTHER, List.of(account(ACCOUNT, banking(BANK, TENANT))));
    String first = token(RUN);
    String second = token(OTHER);
    AutraJson.JsonObject key = object(request(HttpMethod.POST, BANK, OTHER, second, EVP));
    request(HttpMethod.POST, BANK, RUN, first, EVP);

    reset(RUN, "TEST_RUN");

    assertThat(countKeys(RUN)).isZero();
    assertThat(items(request(HttpMethod.GET, BANK, OTHER, second, ""))).containsExactly(key);
    assertThat(items(request(HttpMethod.GET, BANK, RUN, token(RUN), ""))).isEmpty();
    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().banking())
        .isEqualTo(new AutraBankingIdentity(BANK, TENANT));

    reset(RUN, "ALL");

    assertThat(countKeys(OTHER)).isZero();
    assertThat(merchants.find(OTHER, ACCOUNT)).isPresent();
  }

  @Test
  void reconfiguration_preserves_keys_and_rejects_identity_changes_and_removal_until_reset() {
    String bearer = token(RUN);
    AutraJson.JsonObject key = object(request(HttpMethod.POST, BANK, RUN, bearer, EVP));
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    assertThat(items(request(HttpMethod.GET, BANK, RUN, bearer, ""))).containsExactly(key);
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(ANOTHER_BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(422);
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(BANK, ANOTHER_TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(422);
    assertThat(
            configure(
                    RUN,
                    List.of(
                        account(
                            ACCOUNT,
                            Map.of(
                                "clientId",
                                CLIENT,
                                "clientSecret",
                                SECRET,
                                "documentId",
                                "25055662000190"))))
                .getStatusCode()
                .value())
        .isEqualTo(422);
    assertThat(remove().getStatusCode().value()).isEqualTo(422);
    assertThat(items(request(HttpMethod.GET, BANK, RUN, bearer, ""))).containsExactly(key);

    reset(RUN, "TEST_RUN");
    assertThat(remove().getStatusCode().value()).isEqualTo(200);
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    assertThat(items(request(HttpMethod.GET, BANK, RUN, token(RUN), ""))).isEmpty();
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(ANOTHER_BANK, ANOTHER_TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);
  }

  @Test
  void
      a_key_created_after_configuration_validation_prevents_the_stale_plan_from_changing_its_owner() {
    ProviderConfigurationPlan planned =
        provider.parse(
            new ProviderConfiguration(
                RUN,
                List.of(new ConfiguredAccount(ACCOUNT, banking(ANOTHER_BANK, ANOTHER_TENANT))),
                List.of(),
                List.of(),
                Map.of()));
    request(HttpMethod.POST, BANK, RUN, token(RUN), EVP);

    assertThatThrownBy(
            () ->
                units.keepingOnly(
                    done -> true,
                    () -> {
                      planned.store();
                      return true;
                    }))
        .isInstanceOf(ProviderConfigurationRejectedException.class)
        .hasMessageContaining("Reset the test run first");
    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().banking())
        .isEqualTo(new AutraBankingIdentity(BANK, TENANT));
    assertThat(countKeys(RUN)).isEqualTo(1);
  }

  @Test
  void a_key_created_after_removal_validation_prevents_the_stale_plan_from_removing_its_owner() {
    var removal = provider.forget(RUN, ACCOUNT);
    request(HttpMethod.POST, BANK, RUN, token(RUN), EVP);

    assertThatThrownBy(
            () ->
                units.keepingOnly(
                    done -> true,
                    () -> {
                      removal.remove();
                      return true;
                    }))
        .isInstanceOf(ProviderConfigurationRejectedException.class);
    assertThat(merchants.find(RUN, ACCOUNT)).isPresent();
    assertThat(countKeys(RUN)).isEqualTo(1);
  }

  @Test
  void simultaneous_posts_create_distinct_keys_without_lost_writes() throws Exception {
    String bearer = token(RUN);
    CountDownLatch start = new CountDownLatch(1);
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<AutraJson.JsonObject>> created = new ArrayList<>();
      for (int index = 0; index < PARALLEL_KEYS; index++) {
        created.add(
            workers.submit(
                () -> {
                  assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                  return object(request(HttpMethod.POST, BANK, RUN, bearer, EVP));
                }));
      }
      start.countDown();
      List<AutraJson.JsonObject> keys = new ArrayList<>();
      for (Future<AutraJson.JsonObject> result : created) {
        keys.add(result.get(20, TimeUnit.SECONDS));
      }
      assertThat(keys).hasSize(PARALLEL_KEYS).doesNotHaveDuplicates();
      assertThat(items(request(HttpMethod.GET, BANK, RUN, bearer, "")))
          .containsExactlyInAnyOrderElementsOf(keys);
    }
  }

  @Test
  void setup_waits_for_configuration_and_checks_the_committed_identity() throws Exception {
    String bearer = token(RUN);
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<Boolean> changed =
          workers.submit(
              () ->
                  units.keepingOnly(
                      done -> true,
                      () -> {
                        merchants.lock(RUN, List.of(ACCOUNT));
                        locked.countDown();
                        await(release);
                        merchants.merge(
                            RUN,
                            List.of(
                                AutraMerchant.of(
                                    "account.",
                                    RUN,
                                    new ConfiguredAccount(
                                        ACCOUNT, banking(ANOTHER_BANK, ANOTHER_TENANT)))));
                        return true;
                      }));
      try {
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
        Future<ResponseEntity<String>> creation =
            workers.submit(() -> request(HttpMethod.POST, BANK, RUN, bearer, EVP));
        assertThatThrownBy(() -> creation.get(200, TimeUnit.MILLISECONDS))
            .isInstanceOf(TimeoutException.class);
        release.countDown();
        assertThat(changed.get(10, TimeUnit.SECONDS)).isTrue();
        ResponseEntity<String> refused = creation.get(10, TimeUnit.SECONDS);
        assertThat(refused.getStatusCode().value()).isEqualTo(404);
        assertThat(refused.getBody()).contains("ACCOUNT_NOT_FOUND");
        assertThat(countKeys(RUN)).isZero();
      } finally {
        release.countDown();
      }
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(
          "Interrupted while coordinating the configuration transaction.", interrupted);
    }
  }

  private int countKeys(TestRunId run) {
    return jdbc.sql("select count(*) from autra_banking_pix_key where test_run_id = ?")
        .param(run.value())
        .query(Integer.class)
        .single();
  }

  private ResponseEntity<String> configure(TestRunId run, List<Map<String, Object>> accounts) {
    return http.put()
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
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> remove() {
    return http.delete()
        .uri("/__simulator/autra/config/accounts/" + ACCOUNT + "?testRunId=" + RUN.value())
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private void reset(TestRunId run, String scope) {
    http.post()
        .uri("/__simulator/autra/reset")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", run.value(), "scope", scope))
        .retrieve()
        .toBodilessEntity();
  }

  private String token(TestRunId run) {
    return token(run, CLIENT);
  }

  private String token(TestRunId run, String client) {
    return object(
            http.post()
                .uri("/v1/oauth/token?grant_type=client_credentials")
                .header(TestRunHeader.NAME, run.value())
                .header("Authorization", AutraWire.basic(client, SECRET))
                .retrieve()
                .toEntity(String.class))
        .text("accessToken")
        .orElseThrow();
  }

  private ResponseEntity<String> request(
      HttpMethod method, String accountUuid, TestRunId run, String bearer, String body) {
    return http.method(method)
        .uri("/v1/banking/accounts/" + accountUuid + "/pix-keys")
        .header(TestRunHeader.NAME, run.value())
        .headers(
            headers -> {
              if (!bearer.isEmpty()) {
                headers.setBearerAuth(bearer);
              }
            })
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

  private static List<AutraJson> items(ResponseEntity<String> response) {
    return ((AutraJson.JsonArray) object(response).member("items")).elements();
  }

  private static Map<String, Object> account(String name, Map<String, String> configuration) {
    return Map.of("accountId", name, "configuration", configuration);
  }

  private static Map<String, String> banking(String bank, String tenant) {
    return Map.of(
        "clientId",
        CLIENT,
        "clientSecret",
        SECRET,
        "bankingAccountUuid",
        bank,
        "tenantId",
        tenant,
        "documentId",
        AutraBankingOwners.documentOf(bank),
        "ownerId",
        "owner-0001");
  }
}
