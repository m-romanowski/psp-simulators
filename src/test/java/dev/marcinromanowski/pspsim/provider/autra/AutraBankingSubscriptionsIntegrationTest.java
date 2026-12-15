package dev.marcinromanowski.pspsim.provider.autra;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.credentials.ProviderConfigurationPlan;
import dev.marcinromanowski.pspsim.kernel.credentials.Redaction;
import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfiguration;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurationRejectedException;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.LocalMerchantServer;
import dev.marcinromanowski.pspsim.kernel.webhook.RetryPlan;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

class AutraBankingSubscriptionsIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-banking-hooks-it");
  private static final TestRunId OTHER = TestRunId.of("autra-banking-hooks-other-it");
  private static final String ACCOUNT = "merchant";
  private static final String CLIENT = "synthetic-keys-client";
  private static final String SECRET = "synthetic-keys-secret";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String ANOTHER_BANK = "00000000-0000-0000-0000-000000000001";
  private static final String ANOTHER_TENANT = "00000000-0000-0000-0000-000000000002";
  private static final Instant NOW = Instant.parse("2026-12-03T10:00:00.123456789Z");
  private static final String SEED = "s".repeat(32);
  private static final String ROTATED = "r".repeat(32);
  private static final String TARGET = "https://merchant.example/callback";
  private static final char NUL = 0;

  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock clock;
  @Autowired private AutraProvider provider;
  @Autowired private AutraMerchants merchants;
  @Autowired private UnitOfWork units;
  @Autowired private AutraWebhookSigning signing;
  @Autowired private WebhookDispatcher dispatcher;
  @Autowired private AuditTrail audit;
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
  void setup_replaces_one_persisted_subscription_preserving_its_identity_and_creation() {
    String bearer = token(RUN);
    Instant now = clock.now(RUN);
    AutraJson.JsonObject first =
        subscribe(
            RUN,
            bearer,
            Map.of(
                "url",
                TARGET,
                "secret",
                SEED,
                "eventTypes",
                List.of("pix_payment.received"),
                "enabled",
                false));
    assertThat(first.members().keySet())
        .containsExactlyInAnyOrder(
            "id",
            "tenantId",
            "domain",
            "url",
            "secret",
            "eventTypes",
            "enabled",
            "auth",
            "createdAt",
            "updatedAt",
            "_secretShownOnce");
    assertThat(first.text("tenantId")).contains(TENANT);
    assertThat(first.text("secret")).contains(SEED);
    assertThat(first.text("createdAt")).contains(now.toString());
    assertThat(first.text("id").orElseThrow()).matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                RUN.value(),
                "clock",
                Map.of("fixedNow", now.plusSeconds(10).toString())))
        .retrieve()
        .toBodilessEntity();
    AutraJson.JsonObject next = subscribe(RUN, bearer, Map.of("url", TARGET + "/next"));
    assertThat(next.text("id")).isEqualTo(first.text("id"));
    assertThat(next.text("createdAt")).isEqualTo(first.text("createdAt"));
    assertThat(next.text("updatedAt")).contains(now.plusSeconds(10).toString());
    assertThat(next.text("secret")).contains(SEED);
    assertThat(next.member("enabled")).isEqualTo(AutraJson.flag(true));
    assertThat(next.member("eventTypes")).isEqualTo(AutraJson.array(List.of(AutraJson.text("*"))));
    assertThat(active(RUN)).isEqualTo(SEED);
    assertThat(target(RUN)).isEqualTo(TARGET + "/next");
    assertThat(
            jdbc.sql("select count(*) from autra_banking_pix_subscription where test_run_id = ?")
                .param(RUN.value())
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(
            jdbc.sql("select count(*) from autra_pix_payment where test_run_id = ?")
                .param(RUN.value())
                .query(Integer.class)
                .single())
        .isZero();
  }

  @Test
  void generated_secrets_and_subscriptions_are_isolated_by_run_and_account_and_reset() {
    configure(OTHER, List.of(account(ACCOUNT, banking(BANK, TENANT))));
    Map<String, String> second = new LinkedHashMap<>(banking(ANOTHER_BANK, ANOTHER_TENANT));
    second.put("clientId", "second-client");
    configure(RUN, List.of(account("second", second)));
    String bearer = token(RUN);
    String generated = subscribe(RUN, bearer, Map.of("url", TARGET)).text("secret").orElseThrow();
    assertThat(generated).matches("[0-9a-f]{64}");
    assertThat(subscribe(RUN, bearer, Map.of("url", TARGET)).text("secret")).contains(generated);
    assertThat(subscribe(RUN, token(RUN, "second-client"), Map.of("url", TARGET)).text("secret"))
        .isNotEqualTo(java.util.Optional.of(generated));
    String other =
        subscribe(OTHER, token(OTHER), Map.of("url", TARGET)).text("secret").orElseThrow();
    reset(RUN, "TEST_RUN");
    assertThat(signing.hasRuntime(RUN, ACCOUNT)).isFalse();
    assertThat(active(OTHER)).isEqualTo(other);
    reset(RUN, "ALL");
    assertThat(signing.hasRuntime(OTHER, ACCOUNT)).isFalse();
    assertThat(
            jdbc.sql("select count(*) from autra_banking_pix_subscription")
                .query(Integer.class)
                .single())
        .isZero();
  }

  @Test
  void seed_is_inherited_rotation_survives_reconfiguration_and_reset_restores_the_seed() {
    Map<String, String> seeded = new LinkedHashMap<>(banking(BANK, TENANT));
    seeded.put("webhookSecret", SEED);
    configure(RUN, List.of(account(ACCOUNT, seeded)));
    String bearer = token(RUN);
    assertThat(subscribe(RUN, bearer, Map.of("url", TARGET)).text("secret")).contains(SEED);
    subscribe(RUN, bearer, Map.of("url", TARGET, "secret", ROTATED));
    assertThat(configure(RUN, List.of(account(ACCOUNT, seeded))).getStatusCode().value())
        .isEqualTo(200);
    assertThat(subscribe(RUN, bearer, Map.of("url", TARGET)).text("secret")).contains(ROTATED);
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(422);
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(ANOTHER_BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(422);
    assertThat(remove().getStatusCode().value()).isEqualTo(422);
    reset(RUN, "TEST_RUN");
    assertThat(subscribe(RUN, token(RUN), Map.of("url", TARGET)).text("secret")).contains(SEED);
    reset(RUN, "TEST_RUN");
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking(ANOTHER_BANK, ANOTHER_TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    assertThat(remove().getStatusCode().value()).isEqualTo(200);
  }

  @Test
  void
      stale_configuration_and_removal_plans_recheck_subscription_and_secret_under_the_account_lock() {
    Map<String, String> changed = new LinkedHashMap<>(banking(BANK, TENANT));
    changed.put("webhookSecret", SEED);
    ProviderConfigurationPlan seedPlan =
        provider.parse(
            new ProviderConfiguration(
                RUN,
                List.of(new ConfiguredAccount(ACCOUNT, changed)),
                List.of(),
                List.of(),
                Map.of()));
    ProviderConfigurationPlan identityPlan =
        provider.parse(
            new ProviderConfiguration(
                RUN,
                List.of(new ConfiguredAccount(ACCOUNT, banking(ANOTHER_BANK, ANOTHER_TENANT))),
                List.of(),
                List.of(),
                Map.of()));
    var removal = provider.forget(RUN, ACCOUNT);
    subscribe(RUN, token(RUN), Map.of("url", TARGET));
    for (ProviderConfigurationPlan plan : List.of(seedPlan, identityPlan)) {
      assertThatThrownBy(
              () ->
                  units.keepingOnly(
                      done -> true,
                      () -> {
                        plan.store();
                        return true;
                      }))
          .isInstanceOf(ProviderConfigurationRejectedException.class);
    }
    assertThatThrownBy(
            () ->
                units.keepingOnly(
                    done -> true,
                    () -> {
                      removal.remove();
                      return true;
                    }))
        .isInstanceOf(ProviderConfigurationRejectedException.class);
    assertThat(target(RUN)).isEqualTo(TARGET);
    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().webhookSecret()).isNull();
  }

  @Test
  void rotation_signs_already_queued_checkout_bytes_on_initial_due_and_manual_attempts() {
    String bearer = token(RUN);
    subscribe(RUN, bearer, Map.of("url", TARGET, "secret", SEED));
    try (LocalMerchantServer endpoint =
        new LocalMerchantServer()
            .alwaysAnswering(new LocalMerchantServer.Answer.Respond(503, "retry"))) {
      byte[] raw = "{ \"eventId\": \"stable-event\", \"amount\": 1.00 }".getBytes(UTF_8);
      var queued =
          dispatcher
              .schedule(
                  new WebhookDeliveryRequest(
                      AutraIdentity.AUTRA,
                      RUN,
                      ACCOUNT,
                      "acquiring.financial_transaction",
                      "checkout-pix",
                      endpoint.url(),
                      new WebhookPayload(
                          "application/json",
                          Map.of("User-Agent", List.of("Autra-Webhooks/1.0")),
                          raw,
                          Map.of("eventId", List.of("stable-event"))),
                      "stable-event",
                      new RetryPlan(List.of(Duration.ZERO, Duration.ZERO)),
                      Duration.ofSeconds(1)))
              .getFirst();
      subscribe(RUN, bearer, Map.of("url", TARGET, "secret", ROTATED));
      dispatcher.retry(AutraIdentity.AUTRA, RUN, queued.deliveryId());
      subscribe(RUN, bearer, Map.of("url", TARGET, "secret", SEED));
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
      subscribe(RUN, bearer, Map.of("url", TARGET, "secret", ROTATED));
      dispatcher.retry(AutraIdentity.AUTRA, RUN, queued.deliveryId());
      assertThat(endpoint.received())
          .hasSize(3)
          .allSatisfy(sent -> assertThat(sent.body().getBytes(UTF_8)).containsExactly(raw));
      List<String> expected =
          List.of(
              AutraWebhookSecret.signatureOf(ROTATED, raw),
              AutraWebhookSecret.signatureOf(SEED, raw),
              AutraWebhookSecret.signatureOf(ROTATED, raw));
      assertThat(endpoint.received())
          .extracting(sent -> sent.header(AutraWebhookSigning.SIGNATURE).getFirst())
          .containsExactlyElementsOf(expected);
      assertThat(dispatcher.attemptsOf(queued.deliveryId()))
          .extracting(
              attempt ->
                  java.util.Objects.requireNonNull(attempt.sentHeaders())
                      .get(AutraWebhookSigning.SIGNATURE)
                      .getFirst())
          .containsExactlyElementsOf(expected);
      assertThat(
              dispatcher
                  .find(AutraIdentity.AUTRA, RUN, queued.deliveryId())
                  .orElseThrow()
                  .eventId())
          .isEqualTo("stable-event");
    }
  }

  @Test
  void secret_and_rejected_auth_credentials_are_redacted_from_audit() {
    String bearer = token(RUN);
    subscribe(RUN, bearer, Map.of("url", TARGET, "secret", SEED));
    for (String credential : List.of("password", "token", "value")) {
      assertThat(
              put(
                      RUN,
                      bearer,
                      "pix-payments",
                      Map.of(
                          "url",
                          TARGET,
                          "secret",
                          ROTATED,
                          "auth",
                          Map.of("type", "BASIC", credential, "synthetic-private-value")))
                  .getStatusCode()
                  .value())
          .isEqualTo(400);
    }
    assertThat(active(RUN)).isEqualTo(SEED);
    assertThat(audit.of(AutraIdentity.AUTRA, RUN))
        .filteredOn(record -> record.sanitizedBody().containsKey("secret"))
        .hasSize(5)
        .allSatisfy(
            record ->
                assertThat(record.sanitizedBody())
                    .containsEntry("secret", List.of(Redaction.REDACTED)));
    assertThat(audit.of(AutraIdentity.AUTRA, RUN))
        .filteredOn(record -> record.path() != null && record.path().contains("/banking/webhooks/"))
        .isNotEmpty()
        .allSatisfy(
            record -> {
              String snapshot = record.toString();
              assertThat(snapshot).doesNotContain(SEED, ROTATED, "synthetic-private-value");
            });
  }

  @Test
  void a_nul_character_in_subscription_text_is_refused_before_postgresql_sees_it() {
    String bearer = token(RUN);
    subscribe(RUN, bearer, Map.of("url", TARGET, "secret", SEED));
    Map<Map<String, Object>, String> refusals =
        Map.of(
            Map.of("url", TARGET, "secret", SEED + NUL),
            "BAD_REQUEST",
            Map.of("url", "https://merchant.example/a" + NUL + "b"),
            "INVALID_URL",
            Map.of("url", TARGET + "?a=" + NUL),
            "INVALID_URL",
            Map.of("url", TARGET, "eventTypes", List.of("a" + NUL + "b")),
            "INVALID_EVENT_TYPE");
    refusals.forEach(
        (body, code) -> {
          ResponseEntity<String> refused = put(RUN, bearer, "pix-payments", body);
          assertThat(refused.getStatusCode().value()).as(code).isEqualTo(400);
          assertThat(refused.getBody()).as(code).contains(code);
        });
    assertThat(active(RUN)).isEqualTo(SEED);
    assertThat(target(RUN)).isEqualTo(TARGET);
  }

  @Test
  void invalid_bearer_domain_and_acquiring_only_setup_have_no_subscription_side_effect() {
    assertThat(put(RUN, "not-issued", "pix-payments", "{").getStatusCode().value()).isEqualTo(401);
    String bearer = token(RUN);
    assertThat(put(RUN, bearer, "acquiring", Map.of("url", TARGET)).getStatusCode().value())
        .isEqualTo(400);
    configure(
        RUN,
        List.of(
            account(
                "acquiring",
                Map.of(
                    "clientId", "acquiring-client", "clientSecret", SECRET, "documentId", "123"))));
    assertThat(
            put(RUN, token(RUN, "acquiring-client"), "pix-payments", Map.of("url", TARGET))
                .getStatusCode()
                .value())
        .isEqualTo(404);
    assertThat(signing.hasRuntime(RUN, ACCOUNT)).isFalse();
  }

  @Test
  void simultaneous_replacements_keep_the_subscription_and_its_secret_as_an_atomic_pair()
      throws Exception {
    String bearer = token(RUN);
    CountDownLatch start = new CountDownLatch(1);
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<AutraJson.JsonObject>> results = new ArrayList<>();
      for (int index = 0; index < 8; index++) {
        String suffix = String.valueOf(index);
        results.add(
            workers.submit(
                () -> {
                  assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                  return subscribe(
                      RUN, bearer, Map.of("url", TARGET + "/" + suffix, "secret", SEED + suffix));
                }));
      }
      start.countDown();
      List<AutraJson.JsonObject> responses = new ArrayList<>();
      for (Future<AutraJson.JsonObject> result : results) {
        responses.add(result.get(20, TimeUnit.SECONDS));
      }
      assertThat(responses)
          .extracting(response -> response.text("id").orElseThrow())
          .containsOnly(responses.getFirst().text("id").orElseThrow());
      String suffix = target(RUN).substring((TARGET + "/").length());
      assertThat(active(RUN)).isEqualTo(SEED + suffix);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"TEST_RUN", "ALL"})
  void reset_waits_for_an_inflight_setup_before_clearing_its_secret(String scope) throws Exception {
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<Boolean> setup =
          workers.submit(
              () ->
                  units.keepingOnly(
                      done -> true,
                      () -> {
                        merchants.lock(RUN, List.of(ACCOUNT));
                        signing.reuseOrReplace(RUN, ACCOUNT, SEED);
                        locked.countDown();
                        try {
                          assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException interrupted) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(interrupted);
                        }
                        return true;
                      }));
      try {
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
        Future<?> reset = workers.submit(() -> reset(RUN, scope));
        assertThatThrownBy(() -> reset.get(200, TimeUnit.MILLISECONDS))
            .isInstanceOf(TimeoutException.class);
        release.countDown();
        assertThat(setup.get(10, TimeUnit.SECONDS)).isTrue();
        reset.get(10, TimeUnit.SECONDS);
        assertThat(signing.hasRuntime(RUN, ACCOUNT)).isFalse();
      } finally {
        release.countDown();
      }
    }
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

  private ResponseEntity<String> put(TestRunId run, String bearer, String domain, Object body) {
    return http.put()
        .uri("/v1/banking/webhooks/" + domain)
        .header(TestRunHeader.NAME, run.value())
        .header("Authorization", "Bearer " + bearer)
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private AutraJson.JsonObject subscribe(TestRunId run, String bearer, Map<String, Object> body) {
    return object(put(run, bearer, "pix-payments", body));
  }

  private String active(TestRunId run) {
    return jdbc.sql(
            "select secret from autra_tenant_webhook_secret where test_run_id = ? and account_id = ?")
        .params(run.value(), ACCOUNT)
        .query(String.class)
        .single();
  }

  private String target(TestRunId run) {
    return jdbc.sql(
            "select url from autra_banking_pix_subscription where test_run_id = ? and account_id = ?")
        .params(run.value(), ACCOUNT)
        .query(String.class)
        .single();
  }

  private static AutraJson.JsonObject object(ResponseEntity<String> response) {
    assertThat(response.getStatusCode().value()).isEqualTo(200);
    return AutraJsonReader.objectIn(String.valueOf(response.getBody())).orElseThrow();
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
