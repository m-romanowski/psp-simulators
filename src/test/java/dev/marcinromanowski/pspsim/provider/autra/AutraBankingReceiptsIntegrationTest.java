package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.scenario.NewScenarioRule;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioAction;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioMatch;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRules;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.LocalMerchantServer;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.math.BigDecimal;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

class AutraBankingReceiptsIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-receipt-it");
  private static final TestRunId OTHER = TestRunId.of("autra-receipt-other-it");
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
  @Autowired private ScenarioRules scenarios;
  @Autowired private WebhookDispatcher dispatcher;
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
  void qr_payment_completes_once_exposes_receipt_and_balance_and_keeps_creation_replay() {
    ResponseEntity<String> first = post(body("20.00", "60", KEY));
    var created = object(first);
    String address = address("owner", BANK, created.text("id").orElseThrow());
    assertBalance(RUN, "owner", "0");
    URI qr = URI.create(created.text("qrCode").orElseThrow());
    ResponseEntity<String> paid =
        http.post()
            .uri(URI.create("http://localhost:" + port + qr.getRawPath() + "?" + qr.getRawQuery()))
            .retrieve()
            .toEntity(String.class);
    assertThat(paid.getBody()).contains("COMPLETED").doesNotContain("Pay this Pix");
    assertThat(paid.getHeaders().getFirst("Content-Security-Policy"))
        .contains("form-action 'self'");
    assertThat(paid.getHeaders().getFirst("Cache-Control")).isEqualTo("no-store");
    assertThat(
            object(request(HttpMethod.GET, GET + created.text("id").orElseThrow(), RUN, bearer, ""))
                .text("status"))
        .contains("COMPLETED");
    assertThat(post(body("20", "60", KEY)).getBody()).isEqualTo(first.getBody());
    clock.pin(RUN, NOW.plusSeconds(600));
    for (int i = 0; i < 3; i++) {
      assertThat(complete(address)).isInstanceOf(HostedCompletionOutcome.Completed.class);
    }
    assertBalance(RUN, "owner", "20");
    assertThat(provider.state(RUN, address).orElseThrow().ledger().operations()).hasSize(1);
    assertThat(provider.state(RUN, address).orElseThrow().relatedObjects())
        .containsKeys("endToEnd", "paidAt", "eventId");
    assertThat(count(RUN, "autra_banking_pix_receipt")).isEqualTo(1);
    assertThat(count(RUN, "autra_banking_pix_received_event")).isEqualTo(1);
    assertThat(count(RUN, "simulator_webhook_delivery")).isZero();
    assertThat(
            http.get()
                .uri("/ui/x/autra/pix-banking?testRunId=" + RUN.value())
                .retrieve()
                .body(String.class))
        .contains("Banking balances", "20", "endToEnd", "COMPLETED");
    assertBalance(RUN, "other", "0");
    assertThat(balance(RUN, "absent").getStatusCode().value()).isEqualTo(404);
    assertThat(balance(OTHER, "owner").getStatusCode().value()).isEqualTo(404);
    reset(RUN);
    assertThat(count(RUN, "autra_banking_pix_receipt")).isZero();
    assertThat(count(RUN, "autra_banking_pix_received_event")).isZero();
    assertBalance(RUN, "owner", "0");
  }

  @Test
  void concurrent_payments_credit_each_charge_once_and_sum_the_account() throws Exception {
    String first =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    String second =
        address(
            "owner", BANK, object(post(body("7.50", "60", KEY + "1"))).text("id").orElseThrow());
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<HostedCompletionOutcome>> pending = new ArrayList<>();
      for (int i = 0; i < 12; i++) {
        String charge = i % 2 == 0 ? first : second;
        pending.add(workers.submit(() -> complete(charge)));
      }
      for (var result : pending) {
        assertThat(result.get(15, TimeUnit.SECONDS))
            .isInstanceOf(HostedCompletionOutcome.Completed.class);
      }
    }
    assertBalance(RUN, "owner", "27.5");
    assertThat(count(RUN, "autra_banking_pix_receipt")).isEqualTo(2);
    assertThat(provider.theObjectsItHoldsUnder(RUN, List.of(first, second)))
        .allSatisfy(state -> assertThat(state.nativeStatus()).isEqualTo("COMPLETED"));
  }

  @Test
  void expiry_and_wrong_scope_never_create_a_receipt() {
    String address =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    assertThat(
            provider.complete(
                new HostedCompletionRequest(
                    OTHER, address, PayerOutcome.PAID, null, ObjectOrigin.CONTROL_API)))
        .isInstanceOf(HostedCompletionOutcome.NoSuchObject.class);
    clock.pin(RUN, NOW.plusSeconds(60));
    assertThat(complete(address)).isInstanceOf(HostedCompletionOutcome.RefusedByTheProvider.class);
    assertThat(count(RUN, "autra_banking_pix_receipt")).isZero();
    assertBalance(RUN, "owner", "0");
  }

  @Test
  void event_insert_failure_rolls_back_receipt_and_balance() {
    String address =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    jdbc.sql(
            "alter table autra_banking_pix_received_event add constraint slice9_event_failure check (test_run_id <> 'autra-receipt-it') not valid")
        .update();
    try {
      assertThatThrownBy(() -> complete(address))
          .isInstanceOf(DataIntegrityViolationException.class);
      assertThat(count(RUN, "autra_banking_pix_receipt")).isZero();
      assertThat(count(RUN, "autra_banking_pix_received_event")).isZero();
      assertBalance(RUN, "owner", "0");
      assertThat(provider.state(RUN, address).orElseThrow().nativeStatus()).isEqualTo("ACTIVE");
    } finally {
      jdbc.sql("alter table autra_banking_pix_received_event drop constraint slice9_event_failure")
          .update();
    }
    assertThat(complete(address)).isInstanceOf(HostedCompletionOutcome.Completed.class);
  }

  @Test
  void payer_fault_before_operation_leaves_no_payment_and_after_commit_can_be_replayed() {
    var created = object(post(body("20", "60", KEY)));
    URI qr = URI.create(created.text("qrCode").orElseThrow());
    String url = "http://localhost:" + port + qr.getRawPath() + "?" + qr.getRawQuery();
    var before =
        scenarios.add(
            new NewScenarioRule(
                AutraIdentity.AUTRA,
                RUN,
                10,
                ScenarioMatch.anyRequest().naming("POST /autra/pix-banking/pay"),
                new ScenarioAction.TransportFaultInsteadOfOperation(
                    new TransportFault.ServerError(503)),
                null));
    assertThat(pay(url).getStatusCode().value()).isEqualTo(503);
    assertThat(count(RUN, "autra_banking_pix_receipt")).isZero();
    scenarios.remove(AutraIdentity.AUTRA, RUN, before.scenarioId());
    var after =
        scenarios.add(
            new NewScenarioRule(
                AutraIdentity.AUTRA,
                RUN,
                10,
                ScenarioMatch.anyRequest().naming("POST /autra/pix-banking/pay"),
                new ScenarioAction.TransportFaultAlways(new TransportFault.ServerError(502)),
                null));
    assertThat(pay(url).getStatusCode().value()).isEqualTo(502);
    assertThat(count(RUN, "autra_banking_pix_receipt")).isEqualTo(1);
    assertBalance(RUN, "owner", "20");
    scenarios.remove(AutraIdentity.AUTRA, RUN, after.scenarioId());
    assertThat(pay(url).getBody()).contains("COMPLETED");
    assertThat(count(RUN, "autra_banking_pix_receipt")).isEqualTo(1);
  }

  @Test
  void received_event_survives_without_subscription_and_redelivery_reuses_its_original_bytes() {
    String address =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    complete(address);
    String raw =
        jdbc.sql("select body from autra_banking_pix_received_event where test_run_id = ?")
            .param(RUN.value())
            .query(String.class)
            .single();
    String eventId = AutraJsonReader.objectIn(raw).orElseThrow().text("eventId").orElseThrow();
    String seed = "s".repeat(32);
    try (LocalMerchantServer endpoint =
        new LocalMerchantServer()
            .alwaysAnswering(new LocalMerchantServer.Answer.Respond(503, "retry"))) {
      object(
          request(
              HttpMethod.PUT,
              "/v1/banking/webhooks/pix-payments",
              RUN,
              bearer,
              "{\"url\":\"https://merchant.example/callback\",\"secret\":\"" + seed + "\"}"));
      jdbc.sql("update autra_banking_pix_subscription set url = ? where test_run_id = ?")
          .params(endpoint.url(), RUN.value())
          .update();
      clock.pin(RUN, NOW.plusSeconds(120));
      var jobs =
          provider.schedule(
              new WebhookScheduleRequest(
                  RUN, address, "pix_payment.received", eventId, null, ObjectOrigin.CONTROL_API));
      assertThat(jobs).hasSize(1);
      var job =
          dispatcher.find(AutraIdentity.AUTRA, RUN, jobs.getFirst().webhookJobId()).orElseThrow();
      assertThat(job.eventId()).isEqualTo(eventId);
      assertThat(endpoint.received())
          .singleElement()
          .satisfies(
              sent -> {
                assertThat(sent.body()).isEqualTo(raw);
                assertThat(sent.header("X-Autra-Signature"))
                    .containsExactly(
                        AutraWebhookSecret.signatureOf(seed, raw.getBytes(StandardCharsets.UTF_8)));
              });
      object(
          request(
              HttpMethod.PUT,
              "/v1/banking/webhooks/pix-payments",
              RUN,
              bearer,
              "{\"url\":\"https://merchant.example/next\",\"secret\":\"" + "r".repeat(32) + "\"}"));
      clock.pin(RUN, NOW.plusSeconds(180));
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
      assertThat(endpoint.received())
          .hasSize(2)
          .allSatisfy(sent -> assertThat(sent.body()).isEqualTo(raw));
      assertThat(endpoint.received().getLast().header("X-Autra-Signature"))
          .containsExactly(
              AutraWebhookSecret.signatureOf("r".repeat(32), raw.getBytes(StandardCharsets.UTF_8)));
      assertThat(
              dispatcher.find(AutraIdentity.AUTRA, RUN, job.deliveryId()).orElseThrow().targetUrl())
          .isEqualTo(endpoint.url());
      assertBalance(RUN, "owner", "20");
      assertThat(count(RUN, "autra_banking_pix_received_event")).isEqualTo(1);
      assertThat(
              jdbc.sql(
                      "select sanitized_body from simulator_audit_record where test_run_id = ? and direction = 'OUTBOUND_REQUEST'")
                  .param(RUN.value())
                  .query(String.class)
                  .list())
          .allSatisfy(body -> assertThat(body).doesNotContain("Simulator Payer", "00000000000"));
    }
  }

  @Test
  void shared_control_and_ui_complete_banking_without_collecting_a_card() {
    String address =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    var response =
        http.post()
            .uri("/__simulator/autra/hosted/" + address + "/complete")
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("testRunId", RUN.value(), "outcome", "PAID"))
            .retrieve()
            .toEntity(String.class);
    assertThat(response.getStatusCode().value()).isEqualTo(200);
    String next =
        address("owner", BANK, object(post(body("3", "60", KEY + "1"))).text("id").orElseThrow());
    var form = new LinkedMultiValueMap<String, String>();
    form.add("provider", "autra");
    form.add("testRunId", RUN.value());
    form.add("providerObjectId", next);
    form.add("outcome", "PAID");
    form.add("confirm", "yes");
    form.add("returnTo", "/ui/x/autra/pix-banking");
    http.post()
        .uri("/ui/objects/complete")
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(form)
        .retrieve()
        .toBodilessEntity();
    assertThat(provider.state(RUN, next).orElseThrow().nativeStatus()).isEqualTo("COMPLETED");
    assertThat(
            jdbc.sql(
                    "select receipt_origin from autra_banking_pix_receipt where test_run_id = ? order by receipt_origin")
                .param(RUN.value())
                .query(String.class)
                .list())
        .containsExactly("CONTROL_API", "UI");
    assertBalance(RUN, "owner", "23");
  }

  @Test
  void delivery_queue_failure_rolls_back_the_already_written_money_and_event() {
    String address =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    object(
        request(
            HttpMethod.PUT,
            "/v1/banking/webhooks/pix-payments",
            RUN,
            bearer,
            "{\"url\":\"https://merchant.example/callback\"}"));
    jdbc.sql(
            "alter table simulator_webhook_delivery add constraint slice9_queue_failure check (test_run_id <> 'autra-receipt-it') not valid")
        .update();
    try {
      assertThatThrownBy(() -> complete(address))
          .isInstanceOf(DataIntegrityViolationException.class);
      assertThat(count(RUN, "autra_banking_pix_receipt")).isZero();
      assertThat(count(RUN, "autra_banking_pix_received_event")).isZero();
      assertThat(count(RUN, "simulator_webhook_delivery")).isZero();
      assertBalance(RUN, "owner", "0");
      assertThat(provider.state(RUN, address).orElseThrow().nativeStatus()).isEqualTo("ACTIVE");
    } finally {
      jdbc.sql("alter table simulator_webhook_delivery drop constraint slice9_queue_failure")
          .update();
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"drop", "delay", "duplicate"})
  void delivery_scenarios_never_repeat_the_credit(String shape) {
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      object(
          request(
              HttpMethod.PUT,
              "/v1/banking/webhooks/pix-payments",
              RUN,
              bearer,
              "{\"url\":\"https://merchant.example/callback\"}"));
      jdbc.sql("update autra_banking_pix_subscription set url = ? where test_run_id = ?")
          .params(endpoint.url(), RUN.value())
          .update();
      ScenarioAction action =
          switch (shape) {
            case "drop" -> new ScenarioAction.DeliveryDropped();
            case "delay" -> new ScenarioAction.DeliveryDelayed(Duration.ofSeconds(30));
            default -> new ScenarioAction.DeliveryDuplicated();
          };
      scenarios.add(
          new NewScenarioRule(
              AutraIdentity.AUTRA,
              RUN,
              10,
              ScenarioMatch.anyRequest().reporting("pix_payment.received"),
              action,
              null));
      String address =
          address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
      var completed = (HostedCompletionOutcome.Completed) complete(address);
      assertThat(completed.webhookJobIds()).hasSize(shape.equals("duplicate") ? 2 : 1);
      assertThat(endpoint.received()).hasSize(shape.equals("duplicate") ? 2 : 0);
      if (shape.equals("delay")) {
        clock.pin(RUN, NOW.plusSeconds(30));
        assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
        assertThat(endpoint.received()).hasSize(1);
      }
      complete(address);
      assertBalance(RUN, "owner", "20");
      assertThat(count(RUN, "autra_banking_pix_receipt")).isEqualTo(1);
      assertThat(count(RUN, "autra_banking_pix_received_event")).isEqualTo(1);
    }
  }

  @Test
  void control_and_ui_redeliver_the_same_event_with_default_optional_fields() {
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      object(
          request(
              HttpMethod.PUT,
              "/v1/banking/webhooks/pix-payments",
              RUN,
              bearer,
              "{\"url\":\"https://merchant.example/callback\"}"));
      jdbc.sql("update autra_banking_pix_subscription set url = ? where test_run_id = ?")
          .params(endpoint.url(), RUN.value())
          .update();
      String address =
          address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
      complete(address);
      var form = new LinkedMultiValueMap<String, String>();
      form.add("provider", "autra");
      form.add("testRunId", RUN.value());
      form.add("providerObjectId", address);
      form.add("eventType", "");
      form.add("confirm", "yes");
      form.add("returnTo", "/ui/x/autra/pix-banking");
      http.post()
          .uri("/ui/objects/webhook")
          .contentType(MediaType.APPLICATION_FORM_URLENCODED)
          .body(form)
          .retrieve()
          .toBodilessEntity();
      http.post()
          .uri("/__simulator/autra/webhooks")
          .contentType(MediaType.APPLICATION_JSON)
          .body(
              Map.of(
                  "testRunId",
                  RUN.value(),
                  "providerObjectId",
                  address,
                  "eventType",
                  "",
                  "reuseEventId",
                  "",
                  "operation",
                  "SEND"))
          .retrieve()
          .toBodilessEntity();
      assertThat(endpoint.received()).hasSize(3);
      String original = endpoint.received().getFirst().body();
      assertThat(endpoint.received())
          .allSatisfy(sent -> assertThat(sent.body()).isEqualTo(original));
      assertBalance(RUN, "owner", "20");
      assertThat(count(RUN, "autra_banking_pix_receipt")).isEqualTo(1);
      assertThat(count(RUN, "autra_banking_pix_received_event")).isEqualTo(1);
    }
  }

  @Test
  void received_money_is_isolated_across_runs_and_simulator_accounts_and_reset() {
    configure(OTHER);
    String otherRunBearer = token(OTHER, "owner");
    String otherRunKey =
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + BANK + "/pix-keys",
                    OTHER,
                    otherRunBearer,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow();
    String anotherBearer = token(RUN, "other");
    String anotherKey =
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + OTHER_BANK + "/pix-keys",
                    RUN,
                    anotherBearer,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow();
    String owned =
        address("owner", BANK, object(post(body("20", "60", KEY))).text("id").orElseThrow());
    String elsewhere =
        address(
            "owner",
            BANK,
            object(
                    request(
                        HttpMethod.POST,
                        PATH,
                        OTHER,
                        otherRunBearer,
                        body("7", "60", KEY).replace(pixKey, otherRunKey)))
                .text("id")
                .orElseThrow());
    String another =
        address(
            "other",
            OTHER_BANK,
            object(
                    request(
                        HttpMethod.POST,
                        PATH,
                        RUN,
                        anotherBearer,
                        body("3", "60", KEY).replace(pixKey, anotherKey).replace(BANK, OTHER_BANK)))
                .text("id")
                .orElseThrow());
    complete(owned);
    complete(another);
    assertThat(
            provider.complete(
                new HostedCompletionRequest(
                    OTHER, elsewhere, PayerOutcome.PAID, null, ObjectOrigin.CONTROL_API)))
        .isInstanceOf(HostedCompletionOutcome.Completed.class);
    assertBalance(RUN, "owner", "20");
    assertBalance(RUN, "other", "3");
    assertBalance(OTHER, "owner", "7");
    reset(RUN);
    assertBalance(RUN, "owner", "0");
    assertBalance(RUN, "other", "0");
    assertBalance(OTHER, "owner", "7");
    assertThat(count(OTHER, "autra_banking_pix_receipt")).isEqualTo(1);
    assertThat(count(OTHER, "autra_banking_pix_received_event")).isEqualTo(1);
  }

  @Test
  void an_amount_at_the_upper_bound_is_paid_into_the_balance_and_the_ledger() {
    var created = object(post(body("9999999999.99", "60", KEY)));
    String address = address("owner", BANK, created.text("id").orElseThrow());

    assertThat(pay(theQrOf(created)).getStatusCode().value()).isEqualTo(200);

    assertBalance(RUN, "owner", "9999999999.99");
    assertThat(provider.state(RUN, address).orElseThrow().ledger().operations()).hasSize(1);
  }

  private String theQrOf(AutraJson.JsonObject created) {
    URI qr = URI.create(created.text("qrCode").orElseThrow());
    return "http://localhost:" + port + qr.getRawPath() + "?" + qr.getRawQuery();
  }

  private void assertBalance(TestRunId run, String owner, String expected) {
    var response = object(balance(run, owner));
    assertThat(new BigDecimal(response.number("balance").orElseThrow()))
        .isEqualByComparingTo(expected);
    assertThat(response.text("currency")).contains("BRL");
    assertThat(response.text("accountId")).contains(owner);
  }

  private HostedCompletionOutcome complete(String address) {
    return provider.complete(
        new HostedCompletionRequest(
            RUN, address, PayerOutcome.PAID, null, ObjectOrigin.CONTROL_API));
  }

  private ResponseEntity<String> pay(String url) {
    return http.post()
        .uri(URI.create(url))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> balance(TestRunId run, String owner) {
    return http.get()
        .uri("/__simulator/autra/accounts/" + owner + "/balance?testRunId=" + run.value())
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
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
