package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.scenario.NewScenarioRule;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioAction;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioMatch;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRules;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.DeliveryState;
import dev.marcinromanowski.pspsim.kernel.webhook.LocalMerchantServer;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDelivery;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.web.client.RestClient;

class AutraBankingReversalWebhooksIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-reversal-webhook-it");
  private static final TestRunId OTHER = TestRunId.of("autra-reversal-webhook-other-it");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String CHARGES = "/v1/banking/pix/charges/immediate";
  private static final String REVERSALS = "/v1/banking/pix/reversals";
  private static final String SUBSCRIPTION = "/v1/banking/webhooks/pix-payments";
  private static final String SEED = "s".repeat(32);
  private static final String EVENTS = "autra_banking_pix_reversal_event";
  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private AutraProvider provider;
  @Autowired private FixedTimes clock;
  @Autowired private ScenarioRules scenarios;
  @Autowired private WebhookDispatcher dispatcher;
  private RestClient http;
  private final Map<TestRunId, String> bearers = new HashMap<>();
  private final Map<TestRunId, String> pixKeys = new HashMap<>();
  private int charges;

  @BeforeEach
  void setup() {
    http = RestClient.create("http://localhost:" + port);
    configure(RUN);
  }

  @AfterEach
  void resetRuns() {
    reset(RUN);
    reset(OTHER);
  }

  @Test
  void an_accepted_reversal_sends_one_signed_completed_event_carrying_its_stored_bytes() {
    reset(RUN);
    configure(RUN, Map.of("documentId", "12345678000190", "ownerId", "owner-7"));
    String txId = paid(RUN, "20.00");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url(), "[\"*\"]");

      ResponseEntity<String> accepted =
          reverse(
              RUN, byKey(txId, "5.50", ",\"description\":\"partial\",\"idempotencyKey\":\"r1\""));

      String id = object(accepted).text("id").orElseThrow();
      String stored = storedBody(RUN);
      assertThat(endpoint.received())
          .singleElement()
          .satisfies(
              sent -> {
                assertThat(sent.body()).isEqualTo(stored);
                assertThat(sent.header("X-Autra-Signature"))
                    .containsExactly(
                        AutraWebhookSecret.signatureOf(
                            SEED, stored.getBytes(StandardCharsets.UTF_8)));
                assertThat(sent.header("User-Agent")).containsExactly("Autra-Webhooks/1.0");
              });
      String eventId = AutraJsonReader.objectIn(stored).orElseThrow().text("eventId").orElseThrow();
      assertThat(UUID.fromString(eventId).version()).isEqualTo(7);
      String endToEnd = storedEndToEnd(RUN, id);
      assertThat(endToEnd).matches("E00000000202612041000[0-9A-F]{11}");
      assertThat(stored)
          .isEqualTo(
              "{\"eventId\":\""
                  + eventId
                  + "\",\"eventType\":\"pix_reversal.completed\","
                  + "\"occurredAt\":\"2026-12-04T10:00:00Z\",\"tenantId\":\""
                  + TENANT
                  + "\",\"status\":\"COMPLETED\",\"userDocument\":\"12345678000190\","
                  + "\"ownerId\":\"owner-7\",\"accountUuid\":\""
                  + BANK
                  + "\",\"endToEnd\":\""
                  + endToEnd
                  + "\",\"amount\":5.50,\"counterpartyName\":\"Simulator Payer\","
                  + "\"operationData\":{\"txId\":\""
                  + txId
                  + "\",\"paidAt\":\"2026-12-04T10:00:00Z\",\"creditor\":{"
                  + "\"name\":\"Simulator Payer\",\"document\":\"00000000000\","
                  + "\"bank\":\"00000000\",\"branch\":\"0001\",\"account\":\"00000001\"}}}");
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .singleElement()
          .satisfies(
              delivery -> {
                assertThat(delivery.eventType()).isEqualTo("pix_reversal.completed");
                assertThat(delivery.eventId()).isEqualTo(eventId);
                assertThat(delivery.providerObjectId()).isEqualTo(reversalAddress(id));
                assertThat(delivery.state()).isEqualTo(DeliveryState.DELIVERED);
              });
      assertThat(object(get(RUN, REVERSALS + "/" + id)).text("status")).contains("COMPLETED");

      ResponseEntity<String> repeated =
          reverse(
              RUN, byKey(txId, "5.5", ",\"description\":\"partial\",\"idempotencyKey\":\"r1\""));
      assertThat(repeated.getStatusCode().value()).isEqualTo(200);
      assertThat(repeated.getBody())
          .isEqualTo(
              "{\"id\":\""
                  + id
                  + "\",\"accountUuid\":\""
                  + BANK
                  + "\",\"originalBusinessKey\":\""
                  + txId
                  + "\",\"businessKey\":\"r1\",\"amount\":5.50,\"currency\":\"BRL\","
                  + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\","
                  + "\"description\":\"partial\",\"createdAt\":\"2026-12-04T10:00:00Z\","
                  + "\"completedAt\":\"2026-12-04T10:00:00Z\"}");
      assertThat(repeated.getBody()).isEqualTo(get(RUN, REVERSALS + "/" + id).getBody());
      assertThat(endpoint.received()).hasSize(1);
      assertThat(count(RUN, EVENTS)).isEqualTo(1);
    }
  }

  @Test
  void the_incubated_features_name_the_reversal_and_its_key_and_admit_the_explicit_filter() {
    configure(RUN, Map.of("incubating", "reversal-correlation, reversal-event-filter"));
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url(), "[\"pix_reversal.completed\"]");

      String keyed =
          object(reverse(RUN, byKey(txId, "2", ",\"idempotencyKey\":\"r9\"")))
              .text("id")
              .orElseThrow();
      String keyless = object(reverse(RUN, byKey(txId, "3", ""))).text("id").orElseThrow();

      assertThat(endpoint.received())
          .extracting(sent -> sent.body().substring(sent.body().indexOf("\"00000001\"}")))
          .containsExactly(
              "\"00000001\"},\"reversalId\":\"" + keyed + "\",\"idempotencyKey\":\"r9\"}}",
              "\"00000001\"},\"reversalId\":\"" + keyless + "\"}}");
    }
  }

  @Test
  void the_recorded_delivery_withholds_the_receiver_of_the_refund_wherever_it_is_read() {
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url(), "[\"*\"]");
      reverse(RUN, byKey(txId, "2", ""));

      assertThat(endpoint.received().getFirst().body())
          .as("the receiver itself is sent the creditor in full")
          .contains("\"name\":\"Simulator Payer\",\"document\":\"00000000000\"");
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN).getFirst().payload().sanitizedBody())
          .containsEntry("counterpartyName", List.of("[redacted]"))
          .containsEntry("operationData.creditor.name", List.of("[redacted]"))
          .containsEntry("operationData.creditor.document", List.of("[redacted]"))
          .containsEntry("operationData.creditor.bank", List.of("[redacted]"))
          .containsEntry("operationData.creditor.branch", List.of("[redacted]"))
          .containsEntry("operationData.creditor.account", List.of("[redacted]"))
          .containsEntry("accountUuid", List.of(BANK))
          .containsEntry("amount", List.of("2"));
      String listed =
          http.get()
              .uri("/__simulator/autra/webhooks?testRunId=" + RUN.value())
              .retrieve()
              .body(String.class);
      assertThat(listed)
          .contains(
              "\"counterpartyName\":[\"[redacted]\"]",
              "\"operationData.creditor.name\":[\"[redacted]\"]",
              "\"operationData.creditor.document\":[\"[redacted]\"]",
              "\"operationData.creditor.bank\":[\"[redacted]\"]",
              "\"operationData.creditor.branch\":[\"[redacted]\"]",
              "\"operationData.creditor.account\":[\"[redacted]\"]")
          .doesNotContain("Simulator Payer", "00000000000", "\"0001\"", "\"00000001\"");
    }
  }

  @Test
  void without_the_incubated_filter_a_subscription_naming_the_reversal_event_is_refused() {
    ResponseEntity<String> refused =
        request(
            HttpMethod.PUT,
            SUBSCRIPTION,
            RUN,
            "{\"url\":\"https://merchant.example/callback\","
                + "\"eventTypes\":[\"pix_payment.received\",\"pix_reversal.completed\"]}");

    assertThat(refused.getStatusCode().value()).isEqualTo(400);
    assertThat(refused.getBody())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"INVALID_EVENT_TYPE\",\"msg\":\"pix_reversal.completed"
                + " cannot be subscribed to by name yet. Subscribe with * to receive it.\"}]}");
    assertThat(count(RUN, "autra_banking_pix_subscription")).isZero();
  }

  @Test
  void the_return_credited_event_is_refused_by_name_without_the_filter_and_subscribed_with_it() {
    String body =
        "{\"url\":\"https://merchant.example/callback\","
            + "\"eventTypes\":[\"pix_payment.received\",\"pix_reversal.received\"]}";
    ResponseEntity<String> refused = request(HttpMethod.PUT, SUBSCRIPTION, RUN, body);

    assertThat(refused.getStatusCode().value()).isEqualTo(400);
    assertThat(refused.getBody())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"INVALID_EVENT_TYPE\",\"msg\":\"pix_reversal.received"
                + " cannot be subscribed to by name yet. Subscribe with * to receive it.\"}]}");
    assertThat(count(RUN, "autra_banking_pix_subscription")).isZero();

    configure(RUN, Map.of("incubating", "reversal-event-filter"));
    ResponseEntity<String> subscribed = request(HttpMethod.PUT, SUBSCRIPTION, RUN, body);

    assertThat(subscribed.getStatusCode().value()).as(subscribed.getBody()).isEqualTo(200);
    assertThat(subscribed.getBody())
        .contains("\"eventTypes\":[\"pix_payment.received\",\"pix_reversal.received\"]");
    assertThat(count(RUN, "autra_banking_pix_subscription")).isEqualTo(1);
  }

  @Test
  void a_subscription_naming_only_the_return_credited_event_receives_no_reversal_event() {
    configure(RUN, Map.of("incubating", "reversal-event-filter"));
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url(), "[\"pix_reversal.received\"]");

      object(reverse(RUN, byKey(txId, "2", "")));

      assertThat(count(RUN, EVENTS)).isEqualTo(1);
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      assertThat(endpoint.received()).isEmpty();
    }
  }

  @Test
  void a_filter_subscribed_while_incubated_receives_nothing_once_the_feature_is_unlisted() {
    configure(RUN, Map.of("incubating", "reversal-event-filter"));
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url(), "[\"pix_reversal.completed\"]");
      String id = object(reverse(RUN, byKey(txId, "1", ""))).text("id").orElseThrow();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .extracting(WebhookDelivery::providerObjectId)
          .containsExactly(reversalAddress(id));

      configure(RUN);
      String unlisted = object(reverse(RUN, byKey(txId, "1", ""))).text("id").orElseThrow();

      assertThat(count(RUN, EVENTS)).isEqualTo(2);
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .as("nothing is queued for the reversal accepted once the feature is unlisted")
          .extracting(WebhookDelivery::providerObjectId)
          .containsExactly(reversalAddress(id))
          .doesNotContain(reversalAddress(unlisted));
      assertThat(endpoint.received()).hasSize(1);
      assertRefused(
          send(RUN, reversalAddress(id), "", ""),
          "No enabled pix-payments subscription accepts pix_reversal.completed on this account.");
    }
  }

  @Test
  void a_refused_delivery_is_retried_on_the_plan_until_the_receiver_acknowledges_it() {
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint =
        new LocalMerchantServer()
            .thenAnswering(new LocalMerchantServer.Answer.Respond(503, "no"))) {
      subscribe(RUN, endpoint.url(), "[\"*\"]");
      reverse(RUN, byKey(txId, "2", ""));
      WebhookDelivery first = dispatcher.of(AutraIdentity.AUTRA, RUN).getFirst();
      assertThat(first.state()).isEqualTo(DeliveryState.PENDING);
      assertThat(first.attemptsMade()).isEqualTo(1);
      assertThat(first.nextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));

      clock.pin(RUN, NOW.plus(Duration.ofMinutes(1)));
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);

      assertThat(endpoint.received()).hasSize(2);
      assertThat(endpoint.received().getLast().body())
          .isEqualTo(endpoint.received().getFirst().body());
      WebhookDelivery acknowledged =
          dispatcher.find(AutraIdentity.AUTRA, RUN, first.deliveryId()).orElseThrow();
      assertThat(acknowledged.state()).isEqualTo(DeliveryState.DELIVERED);
      assertThat(acknowledged.attemptsMade()).isEqualTo(2);
      clock.pin(RUN, NOW.plus(Duration.ofHours(2)));
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
    }
  }

  @Test
  void without_a_matching_enabled_subscription_the_reversal_and_its_event_persist_unsent() {
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      reverse(RUN, byKey(txId, "1", ""));
      subscribe(RUN, endpoint.url(), "[\"pix_payment.received\"]");
      reverse(RUN, byKey(txId, "1", ""));
      subscribeDisabled(RUN, endpoint.url());
      reverse(RUN, byKey(txId, "1", ""));
      subscribe(RUN, endpoint.url(), "[\"*\"]");

      assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(3);
      assertThat(count(RUN, EVENTS)).isEqualTo(3);
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      assertThat(endpoint.received()).isEmpty();
      assertBalance(RUN, "17");
    }
  }

  @Test
  void the_control_route_redelivers_the_stored_event_to_the_current_subscription() {
    String txId = paid(RUN, "20");
    try (LocalMerchantServer first = new LocalMerchantServer();
        LocalMerchantServer next = new LocalMerchantServer()) {
      subscribe(RUN, first.url(), "[\"*\"]");
      String id = object(reverse(RUN, byKey(txId, "3", ""))).text("id").orElseThrow();
      String stored = storedBody(RUN);
      String eventId = AutraJsonReader.objectIn(stored).orElseThrow().text("eventId").orElseThrow();
      String rotated = "r".repeat(32);
      subscribeWithSecret(RUN, next.url(), rotated);
      clock.pin(RUN, NOW.plusSeconds(60));

      ResponseEntity<String> sent =
          send(RUN, reversalAddress(id), "pix_reversal.completed", eventId);

      assertThat(sent.getStatusCode().value()).as(sent.getBody()).isEqualTo(201);
      assertThat(first.received()).hasSize(1);
      assertThat(next.received())
          .singleElement()
          .satisfies(
              redelivered -> {
                assertThat(redelivered.body()).isEqualTo(stored);
                assertThat(redelivered.header("X-Autra-Signature"))
                    .containsExactly(
                        AutraWebhookSecret.signatureOf(
                            rotated, stored.getBytes(StandardCharsets.UTF_8)));
              });
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .hasSize(2)
          .extracting(WebhookDelivery::eventId)
          .containsOnly(eventId);
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .extracting(WebhookDelivery::deliveryId)
          .doesNotHaveDuplicates();
      assertThat(send(RUN, reversalAddress(id), "", "").getStatusCode().value()).isEqualTo(201);
      assertThat(next.received()).hasSize(2);
      assertThat(count(RUN, EVENTS)).isEqualTo(1);
      assertBalance(RUN, "17");
    }
  }

  @Test
  void the_control_route_refuses_another_type_another_event_no_recipient_and_an_unlanded_moment() {
    String txId = paid(RUN, "20");
    String id = object(reverse(RUN, byKey(txId, "3", ""))).text("id").orElseThrow();
    String address = reversalAddress(id);

    assertRefused(
        send(RUN, address, "", ""),
        "No enabled pix-payments subscription accepts pix_reversal.completed on this account.");
    subscribe(RUN, "https://merchant.example/callback", "[\"*\"]");
    assertRefused(
        send(RUN, address, "pix_payment.received", ""),
        "A Pix Banking reversal sends pix_reversal.completed.");
    assertRefused(
        send(RUN, address, "", "019a0000-0000-7000-8000-000000000000"),
        "Redelivery must reuse the eventId of this completed reversal.");
    pinned(RUN, NOW.minusSeconds(1));
    assertRefused(
        send(RUN, address, "", ""),
        "This Pix Banking reversal has not completed yet, so its pix_reversal.completed cannot be"
            + " delivered.");
    ResponseEntity<String> unknown =
        send(RUN, reversalAddress("00000000-0000-0000-0000-000000000000"), "", "");
    assertThat(unknown.getStatusCode().value()).isEqualTo(404);
    assertThat(unknown.getBody())
        .contains("This run holds no Pix Banking charge or reversal under that control address.");
    assertThat(send(OTHER, address, "", "").getStatusCode().value()).isEqualTo(404);
    assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"drop", "delay", "duplicate"})
  void delivery_scenarios_shape_the_completed_event_without_another_debit(String shape) {
    String txId = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url(), "[\"*\"]");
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
              ScenarioMatch.anyRequest().reporting("pix_reversal.completed"),
              action,
              null));

      reverse(RUN, byKey(txId, "4", ""));

      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .hasSize(shape.equals("duplicate") ? 2 : 1);
      assertThat(endpoint.received()).hasSize(shape.equals("duplicate") ? 2 : 0);
      if (shape.equals("delay")) {
        clock.pin(RUN, NOW.plusSeconds(30));
        assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
        assertThat(endpoint.received()).hasSize(1);
      }
      assertThat(endpoint.received())
          .allSatisfy(sent -> assertThat(sent.body()).isEqualTo(storedBody(RUN)));
      assertThat(count(RUN, EVENTS)).isEqualTo(1);
      assertBalance(RUN, "16");
    }
  }

  @Test
  void an_event_that_cannot_be_stored_rolls_back_the_reversal_and_its_debit() {
    String txId = paid(RUN, "20");
    jdbc.sql(
            "alter table autra_banking_pix_reversal_event add constraint slice10_event_failure check (test_run_id <> 'autra-reversal-webhook-it') not valid")
        .update();
    try {
      assertThat(reverse(RUN, byKey(txId, "5", "")).getStatusCode().value()).isEqualTo(500);
      assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
      assertThat(count(RUN, EVENTS)).isZero();
      assertBalance(RUN, "20");
    } finally {
      jdbc.sql("alter table autra_banking_pix_reversal_event drop constraint slice10_event_failure")
          .update();
    }
    assertThat(reverse(RUN, byKey(txId, "5", "")).getStatusCode().value()).isEqualTo(200);
    assertThat(count(RUN, EVENTS)).isEqualTo(1);
  }

  @Test
  void the_event_table_holds_one_event_per_reversal_of_its_own_run_and_follows_its_deletion() {
    String txId = paid(RUN, "20");
    String id = object(reverse(RUN, byKey(txId, "5", ""))).text("id").orElseThrow();
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "insert into autra_banking_pix_reversal_event (test_run_id, control_id, event_id, occurred_at, body) values (?, ?, ?, now(), '{}')")
                    .params(RUN.value(), reversalAddress(id), "another")
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "insert into autra_banking_pix_reversal_event (test_run_id, control_id, event_id, occurred_at, body) values (?, ?, ?, now(), '{}')")
                    .params(OTHER.value(), reversalAddress(id), "orphan")
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    String second = object(reverse(RUN, byKey(txId, "5", ""))).text("id").orElseThrow();
    String firstEvent =
        jdbc.sql(
                "select event_id from autra_banking_pix_reversal_event where test_run_id = ? and control_id = ?")
            .params(RUN.value(), reversalAddress(id))
            .query(String.class)
            .single();
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_banking_pix_reversal_event set event_id = ? where test_run_id = ? and control_id = ?")
                    .params(firstEvent, RUN.value(), reversalAddress(second))
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    jdbc.sql("delete from autra_banking_pix_reversal where test_run_id = ?")
        .param(RUN.value())
        .update();
    assertThat(count(RUN, EVENTS)).isZero();
  }

  @Test
  void reset_clears_the_events_of_its_run_and_keeps_another_runs() {
    configure(OTHER);
    reverse(RUN, byKey(paid(RUN, "20"), "1", ""));
    reverse(OTHER, byKey(paid(OTHER, "20"), "2", ""));
    assertThat(count(RUN, EVENTS)).isEqualTo(1);
    assertThat(count(OTHER, EVENTS)).isEqualTo(1);

    reset(RUN);

    assertThat(count(RUN, EVENTS)).isZero();
    assertThat(count(OTHER, EVENTS)).isEqualTo(1);
    assertThat(storedBody(OTHER)).contains("\"amount\":2,");
  }

  private String storedEndToEnd(TestRunId run, String id) {
    return jdbc.sql(
            "select end_to_end from autra_banking_pix_reversal where test_run_id = ? and id = ?")
        .params(run.value(), id)
        .query(String.class)
        .single();
  }

  private void assertRefused(ResponseEntity<String> answer, String message) {
    assertThat(answer.getStatusCode().is4xxClientError()).as(answer.getBody()).isTrue();
    assertThat(answer.getBody()).contains(message);
  }

  private String storedBody(TestRunId run) {
    return jdbc.sql("select body from " + EVENTS + " where test_run_id = ?")
        .param(run.value())
        .query(String.class)
        .single();
  }

  private void pinned(TestRunId run, Instant now) {
    clock.pin(run, now);
    bearers.put(run, token(run));
  }

  private String paid(TestRunId run, String amount) {
    charges++;
    var created =
        object(
            request(
                HttpMethod.POST,
                CHARGES,
                run,
                "{\"accountUuid\":\""
                    + BANK
                    + "\",\"pixKey\":\""
                    + pixKeys.get(run)
                    + "\",\"amount\":"
                    + amount
                    + ",\"idempotencyKey\":\"ABCDEFGHIJKLMNOPQRSTUVWXY"
                    + (char) ('A' + charges)
                    + "\"}"));
    String address = chargeAddress(created.text("id").orElseThrow());
    assertThat(
            provider.complete(
                new HostedCompletionRequest(
                    run, address, PayerOutcome.PAID, null, ObjectOrigin.CONTROL_API)))
        .isInstanceOf(HostedCompletionOutcome.Completed.class);
    return created.text("txId").orElseThrow();
  }

  private static String byKey(String txId, String amount, String extra) {
    return "{\"accountUuid\":\""
        + BANK
        + "\",\"originalBusinessKey\":\""
        + txId
        + "\",\"amount\":"
        + amount
        + ",\"reason\":\"REFUND\""
        + extra
        + "}";
  }

  private void subscribe(TestRunId run, String url, String eventTypes) {
    object(
        request(
            HttpMethod.PUT,
            SUBSCRIPTION,
            run,
            "{\"url\":\""
                + url
                + "\",\"secret\":\""
                + SEED
                + "\",\"eventTypes\":"
                + eventTypes
                + "}"));
  }

  private void subscribeDisabled(TestRunId run, String url) {
    object(
        request(HttpMethod.PUT, SUBSCRIPTION, run, "{\"url\":\"" + url + "\",\"enabled\":false}"));
  }

  private void subscribeWithSecret(TestRunId run, String url, String secret) {
    object(
        request(
            HttpMethod.PUT,
            SUBSCRIPTION,
            run,
            "{\"url\":\"" + url + "\",\"secret\":\"" + secret + "\"}"));
  }

  private ResponseEntity<String> send(
      TestRunId run, String address, String eventType, String reuseEventId) {
    return http.post()
        .uri("/__simulator/autra/webhooks")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                run.value(),
                "providerObjectId",
                address,
                "eventType",
                eventType,
                "reuseEventId",
                reuseEventId,
                "operation",
                "SEND"))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private void assertBalance(TestRunId run, String expected) {
    var response =
        AutraJsonReader.objectIn(
                http.get()
                    .uri("/__simulator/autra/accounts/owner/balance?testRunId=" + run.value())
                    .retrieve()
                    .body(String.class))
            .orElseThrow();
    assertThat(new BigDecimal(response.number("balance").orElseThrow()))
        .isEqualByComparingTo(expected);
  }

  private int count(TestRunId run, String table) {
    return jdbc.sql("select count(*) from " + table + " where test_run_id = ?")
        .param(run.value())
        .query(Integer.class)
        .single();
  }

  private static String chargeAddress(String id) {
    return "pix-banking:charge:" + encoded("owner") + ":" + encoded(BANK) + ":" + encoded(id);
  }

  private static String reversalAddress(String id) {
    return "pix-banking:reversal:" + encoded("owner") + ":" + encoded(BANK) + ":" + encoded(id);
  }

  private static String encoded(String part) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(part.getBytes(StandardCharsets.UTF_8));
  }

  private ResponseEntity<String> reverse(TestRunId run, String body) {
    return request(HttpMethod.POST, REVERSALS, run, body);
  }

  private ResponseEntity<String> get(TestRunId run, String path) {
    return request(HttpMethod.GET, path, run, "");
  }

  private ResponseEntity<String> request(
      HttpMethod method, String path, TestRunId run, String body) {
    return http.method(method)
        .uri(path)
        .header(TestRunHeader.NAME, run.value())
        .headers(headers -> headers.setBearerAuth(bearers.get(run)))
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

  private void configure(TestRunId run) {
    configure(run, Map.of());
  }

  private void configure(TestRunId run, Map<String, String> extra) {
    Map<String, String> configuration = new LinkedHashMap<>();
    configuration.put("clientId", "reversal-webhook-owner");
    configuration.put("clientSecret", "synthetic-reversal-webhook-secret");
    configuration.put("bankingAccountUuid", BANK);
    configuration.put("tenantId", TENANT);
    configuration.put("documentId", "98765432000110");
    configuration.put("ownerId", "owner-0001");
    configuration.putAll(extra);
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
                List.of(Map.of("accountId", "owner", "configuration", configuration))))
        .retrieve()
        .toBodilessEntity();
    bearers.put(run, token(run));
    pixKeys.put(
        run,
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + BANK + "/pix-keys",
                    run,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow());
  }

  private String token(TestRunId run) {
    return object(
            http.post()
                .uri("/v1/oauth/token?grant_type=client_credentials")
                .header(TestRunHeader.NAME, run.value())
                .header(
                    "Authorization",
                    AutraWire.basic("reversal-webhook-owner", "synthetic-reversal-webhook-secret"))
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
