package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.money.OperationKind;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.DeliveryState;
import dev.marcinromanowski.pspsim.kernel.webhook.LocalMerchantServer;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

class AutraBankingReversalScenariosIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-reversal-scenario-it");
  private static final TestRunId OTHER = TestRunId.of("autra-reversal-scenario-other-it");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final Instant LANDED = NOW.plusSeconds(30);
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String OTHER_BANK = "550e8400-e29b-41d4-a716-446655440001";
  private static final String CHARGES = "/v1/banking/pix/charges/immediate";
  private static final String REVERSALS = "/v1/banking/pix/reversals";
  private static final String REVERSE = "POST " + REVERSALS;
  private static final String SUBSCRIPTION = "/v1/banking/webhooks/pix-payments";
  private static final String EVENTS = "autra_banking_pix_reversal_event";
  private static final String DOCUMENT = "12345678000190";
  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private AutraProvider provider;
  @Autowired private FixedTimes clock;
  @Autowired private WebhookDispatcher dispatcher;
  private RestClient http;
  private final Map<TestRunId, String> bearers = new HashMap<>();
  private final Map<TestRunId, String> pixKeys = new HashMap<>();
  private int charges;

  @BeforeEach
  void setup() {
    http = RestClient.create("http://localhost:" + port);
    configure(RUN, "owner", BANK);
  }

  @AfterEach
  void resetRuns() {
    reset(RUN);
    reset(OTHER);
  }

  @Test
  void a_settling_scenario_holds_the_reversal_accepted_and_delivers_its_event_when_it_completes() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      String rule = written(RUN, settling(null));

      ResponseEntity<String> answer = reverse(RUN, byKey(paid.txId(), "5", "settles"));

      var accepted = object(answer);
      String id = accepted.text("id").orElseThrow();
      assertThat(accepted.text("status")).contains("ACCEPTED");
      assertBalance(RUN, "15");
      assertThat(endpoint.received()).isEmpty();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .singleElement()
          .satisfies(
              delivery -> {
                assertThat(delivery.state()).isEqualTo(DeliveryState.PENDING);
                assertThat(delivery.attemptsMade()).isZero();
                assertThat(delivery.nextAttemptAt()).isEqualTo(LANDED);
              });
      assertThat(AutraJsonReader.objectIn(storedEvent(RUN)).orElseThrow().text("occurredAt"))
          .contains(LANDED.toString());

      pinned(RUN, LANDED.minusMillis(1));
      assertThat(get(RUN, REVERSALS + "/" + id).getBody()).isEqualTo(answer.getBody());
      assertThat(ids(list(RUN, "&status=ACCEPTED"))).containsExactly(id);
      assertThat(ids(list(RUN, "&status=COMPLETED"))).isEmpty();
      assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE);
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
      assertRefused(
          send(RUN, reversalAddress(id)),
          "This Pix Banking reversal has not completed yet, so its pix_reversal.completed cannot be"
              + " delivered.");
      assertThat(reverse(RUN, byKey(paid.txId(), "15.01", "over")).getBody())
          .contains("\"code\":\"REVERSAL_REJECTED\"");

      pinned(RUN, LANDED);
      assertThat(get(RUN, REVERSALS + "/" + id).getBody())
          .isEqualTo(
              String.valueOf(answer.getBody())
                  .replace("\"ACCEPTED\"", "\"COMPLETED\"")
                  .replace("}", ",\"completedAt\":\"" + LANDED + "\"}"));
      assertThat(ids(list(RUN, "&status=COMPLETED"))).containsExactly(id);
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
      assertThat(endpoint.received())
          .singleElement()
          .satisfies(sent -> assertThat(sent.body()).isEqualTo(storedEvent(RUN)));
      assertThat(send(RUN, reversalAddress(id)).getStatusCode().value()).isEqualTo(201);
      assertThat(endpoint.received()).hasSize(2);
      assertBalance(RUN, "15");
      var charge = provider.state(RUN, paid.address()).orElseThrow();
      assertThat(charge.normalizedStatus()).isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
      assertThat(charge.ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND);
      assertThat(provider.state(RUN, reversalAddress(id)).orElseThrow().nativeStatus())
          .isEqualTo("COMPLETED");
      assertThat(audited(RUN, rule))
          .filteredOn(record -> "OUTBOUND_RESPONSE".equals(record.get("direction")))
          .singleElement()
          .satisfies(
              record -> {
                assertThat(record).containsEntry("path", REVERSALS);
                assertThat(record).containsEntry("status", 200);
                assertThat(record).containsEntry("scenarioId", rule);
              });
    }
  }

  @Test
  void
      a_full_refund_settling_failed_holds_then_returns_the_amount_and_a_second_full_refund_succeeds() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      String rule = written(RUN, settling("AM04"));

      ResponseEntity<String> answer = reverse(RUN, byKey(paid.txId(), "20", "fails"));

      String id = object(answer).text("id").orElseThrow();
      assertThat(object(answer).text("status")).contains("ACCEPTED");
      assertBalance(RUN, "0");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
      pinned(RUN, LANDED.minusMillis(1));
      assertThat(get(RUN, REVERSALS + "/" + id).getBody()).isEqualTo(answer.getBody());
      assertBalance(RUN, "0");
      assertThat(reverse(RUN, byKey(paid.txId(), "0.01", "early")).getBody())
          .contains("\"code\":\"REVERSAL_REJECTED\"");

      pinned(RUN, LANDED);
      assertThat(get(RUN, REVERSALS + "/" + id).getBody())
          .isEqualTo(
              String.valueOf(answer.getBody())
                  .replace("\"ACCEPTED\"", "\"FAILED\"")
                  .replace(",\"createdAt\"", ",\"lastError\":\"AM04\",\"createdAt\"")
                  .replace("}", ",\"failedAt\":\"" + LANDED + "\"}"));
      assertThat(ids(list(RUN, "&status=FAILED")))
          .as("the failure in processing and the earlier rejection at submission both read FAILED")
          .containsExactly(id, idUnder("early"));
      assertThat(ids(list(RUN, "&status=ACCEPTED"))).isEmpty();
      assertBalance(RUN, "20");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
      var charge = provider.state(RUN, paid.address()).orElseThrow();
      assertThat(charge.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
      assertThat(charge.ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE);
      var state = provider.state(RUN, reversalAddress(id)).orElseThrow();
      assertThat(state.nativeStatus()).isEqualTo("FAILED");
      assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      assertThat(endpoint.received()).isEmpty();
      assertRefused(
          send(RUN, reversalAddress(id)),
          "This Pix Banking reversal has no completed event to deliver.");

      forget(RUN, rule);
      var again = object(reverse(RUN, byKey(paid.txId(), "20", "again")));
      assertThat(again.text("status")).contains("ACCEPTED");
      assertBalance(RUN, "0");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("0");
      assertThatThrownBy(
              () ->
                  jdbc.sql(
                          "update autra_banking_balance set balance = balance - 0.01 where test_run_id = ?")
                      .param(RUN.value())
                      .update())
          .isInstanceOf(DataIntegrityViolationException.class);
      assertThat(object(get(RUN, REVERSALS + "/" + again.text("id").orElseThrow())).text("status"))
          .contains("COMPLETED");
      assertThat(provider.state(RUN, paid.address()).orElseThrow().normalizedStatus())
          .isEqualTo(NormalizedStatus.REFUNDED);
      assertThat(endpoint.received()).hasSize(1);
    }
  }

  @Test
  void
      a_faulted_settling_reversal_reads_failed_until_it_lands_and_then_completes_and_delivers_once() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      Map<String, Object> rule = new LinkedHashMap<>();
      rule.put("testRunId", RUN.value());
      rule.put("priority", 10);
      rule.put("story", "unconfirmed-reversal");
      rule.put("whenState", "Started");
      rule.put("thenState", "retried");
      rule.put("match", Map.of("operation", REVERSE));
      rule.put(
          "action",
          Map.of(
              "type",
              "PROCESSING_THEN_TERMINAL",
              "settlesAfterMs",
              30_000,
              "fault",
              "SERVER_ERROR",
              "httpStatus",
              503));
      ResponseEntity<String> stored = scenario(rule);
      assertThat(stored.getStatusCode().value()).as(stored.getBody()).isEqualTo(201);
      String body = byKey(paid.txId(), "15", "unconfirmed");

      assertThat(reverse(RUN, body).getStatusCode().value()).isEqualTo(503);

      String id = idUnder("unconfirmed");
      ResponseEntity<String> interim = get(RUN, REVERSALS + "/" + id);
      assertThat(interim.getBody())
          .isEqualTo(
              "{\"id\":\""
                  + id
                  + "\",\"accountUuid\":\""
                  + BANK
                  + "\",\"originalBusinessKey\":\""
                  + paid.txId()
                  + "\",\"businessKey\":\"unconfirmed\",\"amount\":15,\"currency\":\"BRL\","
                  + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\","
                  + "\"lastError\":\"The outcome of this reversal is not confirmed yet.\","
                  + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                  + "\"failedAt\":\"2026-12-04T10:00:00Z\"}");
      assertThat(ids(list(RUN, "&status=FAILED"))).containsExactly(id);
      assertThat(ids(list(RUN, "&status=ACCEPTED"))).isEmpty();
      var unconfirmed = provider.state(RUN, reversalAddress(id)).orElseThrow();
      assertThat(unconfirmed.nativeStatus()).isEqualTo("FAILED");
      assertThat(unconfirmed.relatedObjects())
          .containsEntry("lastError", "The outcome of this reversal is not confirmed yet.");
      assertBalance(RUN, "5");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("5");
      assertThat(count(RUN, EVENTS)).isEqualTo(1);
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN))
          .singleElement()
          .satisfies(
              delivery -> {
                assertThat(delivery.state()).isEqualTo(DeliveryState.PENDING);
                assertThat(delivery.nextAttemptAt()).isEqualTo(LANDED);
              });
      assertRefused(
          send(RUN, reversalAddress(id)),
          "This Pix Banking reversal has not completed yet, so its pix_reversal.completed cannot be"
              + " delivered.");

      ResponseEntity<String> retried = reverse(RUN, body);
      assertThat(retried.getStatusCode().value()).isEqualTo(200);
      assertThat(retried.getBody()).isEqualTo(interim.getBody());
      assertThat(reverse(RUN, byKey(paid.txId(), "5.01", "over")).getBody())
          .contains("The reversals of the original Pix would exceed its amount.");

      pinned(RUN, LANDED);
      assertThat(get(RUN, REVERSALS + "/" + id).getBody())
          .isEqualTo(
              "{\"id\":\""
                  + id
                  + "\",\"accountUuid\":\""
                  + BANK
                  + "\",\"originalBusinessKey\":\""
                  + paid.txId()
                  + "\",\"businessKey\":\"unconfirmed\",\"amount\":15,\"currency\":\"BRL\","
                  + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\","
                  + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                  + "\"completedAt\":\"2026-12-04T10:00:30Z\"}");
      assertThat(ids(list(RUN, "&status=COMPLETED"))).containsExactly(id);
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
      assertThat(endpoint.received())
          .singleElement()
          .satisfies(sent -> assertThat(sent.body()).isEqualTo(storedEvent(RUN)));
      assertThat(AutraJsonReader.objectIn(storedEvent(RUN)).orElseThrow().text("occurredAt"))
          .contains(LANDED.toString());
      assertBalance(RUN, "5");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("5");
      var charge = provider.state(RUN, paid.address()).orElseThrow();
      assertThat(charge.normalizedStatus()).isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
      assertThat(charge.ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND);
      assertThat(
              jdbc.sql(
                      "select released_at is null from autra_banking_pix_reversal where"
                          + " test_run_id = ? and id = ?")
                  .params(RUN.value(), id)
                  .query(Boolean.class)
                  .single())
          .isTrue();
    }
  }

  @Test
  void a_delayed_answer_to_a_faulted_settling_reversal_says_accepted_while_reads_say_failed() {
    Paid paid = paid(RUN, "20");
    written(
        RUN,
        Map.<String, Object>of(
            "type",
            "PROCESSING_THEN_TERMINAL",
            "settlesAfterMs",
            30_000,
            "fault",
            "DELAYED_RESPONSE",
            "delayMs",
            50));
    String body = byKey(paid.txId(), "15", "delayed");

    ResponseEntity<String> answered = reverse(RUN, body);

    String id = idUnder("delayed");
    assertThat(answered.getStatusCode().value()).isEqualTo(200);
    assertThat(answered.getBody())
        .isEqualTo(
            "{\"id\":\""
                + id
                + "\",\"accountUuid\":\""
                + BANK
                + "\",\"originalBusinessKey\":\""
                + paid.txId()
                + "\",\"businessKey\":\"delayed\",\"amount\":15,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\"}");
    String failed =
        "{\"id\":\""
            + id
            + "\",\"accountUuid\":\""
            + BANK
            + "\",\"originalBusinessKey\":\""
            + paid.txId()
            + "\",\"businessKey\":\"delayed\",\"amount\":15,\"currency\":\"BRL\","
            + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\","
            + "\"lastError\":\"The outcome of this reversal is not confirmed yet.\","
            + "\"createdAt\":\"2026-12-04T10:00:00Z\","
            + "\"failedAt\":\"2026-12-04T10:00:00Z\"}";
    assertThat(get(RUN, REVERSALS + "/" + id).getBody()).isEqualTo(failed);
    assertThat(ids(list(RUN, "&status=FAILED"))).containsExactly(id);
    assertThat(provider.state(RUN, reversalAddress(id)).orElseThrow().nativeStatus())
        .isEqualTo("FAILED");
    ResponseEntity<String> replayed = reverse(RUN, body);
    assertThat(replayed.getStatusCode().value()).isEqualTo(200);
    assertThat(replayed.getBody())
        .as("a replay is a repeated POST that answers the record as it stands")
        .isEqualTo(failed);
    assertBalance(RUN, "5");
  }

  @Test
  void a_faulted_settling_reversal_naming_a_code_is_admitted() {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("testRunId", RUN.value());
    rule.put("match", Map.of("operation", REVERSE));
    rule.put(
        "action",
        Map.of(
            "type",
            "PROCESSING_THEN_TERMINAL",
            "settlesAfterMs",
            30_000,
            "providerCode",
            "AM04",
            "fault",
            "DROPPED_CONNECTION"));

    ResponseEntity<String> admitted = scenario(rule);

    assertThat(admitted.getStatusCode().value()).as(admitted.getBody()).isEqualTo(201);
  }

  @Test
  void a_faulted_settling_reversal_naming_a_code_reads_failed_unconfirmed_then_lands_failed() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      Map<String, Object> rule = new LinkedHashMap<>();
      rule.put("testRunId", RUN.value());
      rule.put("priority", 10);
      rule.put("story", "unconfirmed-failure");
      rule.put("whenState", "Started");
      rule.put("thenState", "retried");
      rule.put("match", Map.of("operation", REVERSE));
      rule.put(
          "action",
          Map.of(
              "type",
              "PROCESSING_THEN_TERMINAL",
              "settlesAfterMs",
              30_000,
              "providerCode",
              "AM04",
              "fault",
              "SERVER_ERROR",
              "httpStatus",
              503));
      ResponseEntity<String> stored = scenario(rule);
      assertThat(stored.getStatusCode().value()).as(stored.getBody()).isEqualTo(201);
      String body = byKey(paid.txId(), "15", "unconfirmed-failure");

      assertThat(reverse(RUN, body).getStatusCode().value()).isEqualTo(503);

      String id = idUnder("unconfirmed-failure");
      assertThat(get(RUN, REVERSALS + "/" + id).getBody())
          .isEqualTo(
              "{\"id\":\""
                  + id
                  + "\",\"accountUuid\":\""
                  + BANK
                  + "\",\"originalBusinessKey\":\""
                  + paid.txId()
                  + "\",\"businessKey\":\"unconfirmed-failure\",\"amount\":15,"
                  + "\"currency\":\"BRL\",\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\","
                  + "\"status\":\"FAILED\","
                  + "\"lastError\":\"The outcome of this reversal is not confirmed yet.\","
                  + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                  + "\"failedAt\":\"2026-12-04T10:00:00Z\"}");
      assertThat(ids(list(RUN, "&status=FAILED"))).containsExactly(id);
      assertThat(provider.state(RUN, reversalAddress(id)).orElseThrow().relatedObjects())
          .containsEntry("lastError", "The outcome of this reversal is not confirmed yet.");
      assertBalance(RUN, "5");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
      assertThat(reverse(RUN, byKey(paid.txId(), "5.01", "over")).getBody())
          .contains("The reversals of the original Pix would exceed its amount.");
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();

      pinned(RUN, LANDED);
      assertThat(get(RUN, REVERSALS + "/" + id).getBody())
          .isEqualTo(
              "{\"id\":\""
                  + id
                  + "\",\"accountUuid\":\""
                  + BANK
                  + "\",\"originalBusinessKey\":\""
                  + paid.txId()
                  + "\",\"businessKey\":\"unconfirmed-failure\",\"amount\":15,"
                  + "\"currency\":\"BRL\",\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\","
                  + "\"status\":\"FAILED\",\"lastError\":\"AM04\","
                  + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                  + "\"failedAt\":\"2026-12-04T10:00:30Z\"}");
      assertThat(provider.state(RUN, reversalAddress(id)).orElseThrow().relatedObjects())
          .containsEntry("lastError", "AM04");
      assertBalance(RUN, "20");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      assertThat(endpoint.received()).isEmpty();
      assertRefused(
          send(RUN, reversalAddress(id)),
          "This Pix Banking reversal has no completed event to deliver.");
      assertThat(released(id)).isFalse();
      assertThat(reverse(RUN, byKey(paid.txId(), "20.01", "over-after")).getBody())
          .contains("\"code\":\"REVERSAL_REJECTED\"");
      assertThat(released(id)).isTrue();
      assertThat(releasedAt(id)).isEqualTo(LANDED);
      assertHeadroom(paid, "20");
      assertBalance(RUN, "20");
      assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE);
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(endpoint.received()).isEmpty();
    }
  }

  @Test
  void a_terminal_failure_accepts_the_reversal_reads_it_rejected_and_leaves_the_balance_whole() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      written(RUN, action("TERMINAL_FAILURE", "BACEN_UNAVAILABLE", null));

      ResponseEntity<String> answer =
          reverse(RUN, byKey(paid.txId(), "5", "rejected").replace("}", ",\"description\":\"d\"}"));

      String id = object(answer).text("id").orElseThrow();
      assertThat(object(answer).text("status")).contains("ACCEPTED");
      assertThat(get(RUN, REVERSALS + "/" + id).getBody())
          .isEqualTo(
              String.valueOf(answer.getBody())
                  .replace("\"ACCEPTED\"", "\"REJECTED\"")
                  .replace(",\"createdAt\"", ",\"lastError\":\"BACEN_UNAVAILABLE\",\"createdAt\"")
                  .replace("}", ",\"failedAt\":\"" + NOW + "\"}"));
      assertThat(ids(list(RUN, "&status=REJECTED"))).containsExactly(id);
      assertThat(ids(list(RUN, "&status=FAILED"))).isEmpty();
      assertBalance(RUN, "20");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      ResponseEntity<String> repeated =
          reverse(RUN, byKey(paid.txId(), "5", "rejected").replace("}", ",\"description\":\"d\"}"));
      assertThat(repeated.getStatusCode().value()).isEqualTo(200);
      var asItReadsNow = object(repeated);
      assertThat(asItReadsNow.text("id")).contains(id);
      assertThat(asItReadsNow.text("status"))
          .as("a repeat answers the reversal as it reads now, REJECTED")
          .contains("REJECTED");
      assertThat(asItReadsNow.text("lastError")).contains("BACEN_UNAVAILABLE");
      assertThat(asItReadsNow.text("failedAt")).contains("2026-12-04T10:00:00Z");
      assertThat(repeated.getBody()).isEqualTo(get(RUN, REVERSALS + "/" + id).getBody());
      assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
      assertBalance(RUN, "20");
      assertRefused(
          send(RUN, reversalAddress(id)),
          "This Pix Banking reversal has no completed event to deliver.");
      assertThat(endpoint.received()).isEmpty();
    }
  }

  @Test
  void a_submission_refusal_leaves_a_failed_record_and_retries_answer_its_current_state() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      String rule = written(RUN, action("TERMINAL_FAILURE", "REVERSAL_REJECTED", null));
      String body = byKey(paid.txId(), "20", "submission-refused");

      ResponseEntity<String> refused = reverse(RUN, body);

      assertThat(refused.getStatusCode().value()).isEqualTo(422);
      assertThat(refused.getBody())
          .isEqualTo(
              "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\","
                  + "\"msg\":\"The reversal was rejected at submission.\"}]}");
      String id = idUnder("submission-refused");
      var failed = object(get(RUN, REVERSALS + "/" + id));
      assertThat(failed.text("status")).contains("FAILED");
      assertThat(failed.text("lastError")).contains("The reversal was rejected at submission.");
      assertThat(failed.text("failedAt")).contains(NOW.toString());
      assertThat(failed.text("createdAt")).contains(NOW.toString());
      assertThat(ids(list(RUN, "&status=FAILED"))).containsExactly(id);
      assertThat(released(id)).isTrue();
      assertThat(releasedAt(id)).isEqualTo(NOW);
      assertBalance(RUN, "20");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
      assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE);
      assertThat(provider.state(RUN, paid.address()).orElseThrow().normalizedStatus())
          .isEqualTo(NormalizedStatus.SUCCEEDED);
      assertThat(provider.state(RUN, reversalAddress(id)).orElseThrow().ledger().operations())
          .isEmpty();
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      assertThat(endpoint.received()).isEmpty();
      assertThat(audited(RUN, rule))
          .filteredOn(record -> "OUTBOUND_RESPONSE".equals(record.get("direction")))
          .singleElement()
          .satisfies(record -> assertThat(record).containsEntry("status", 422));

      ResponseEntity<String> repeated = reverse(RUN, body);
      assertThat(repeated.getStatusCode().value()).isEqualTo(200);
      assertThat(repeated.getBody()).isEqualTo(get(RUN, REVERSALS + "/" + id).getBody());
      assertThat(
              object(reverse(RUN, byKey("unknown-original", "1", "submission-refused"))).text("id"))
          .contains(id);
      assertThat(reverse(RUN, byKey(paid.txId(), "20", "another-refused")).getStatusCode().value())
          .isEqualTo(422);
      assertThat(idUnder("another-refused")).isNotEqualTo(id);
      assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(2);
      assertBalance(RUN, "20");
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
      assertThat(endpoint.received()).isEmpty();

      forget(RUN, rule);
      assertThat(reverse(RUN, body).getBody()).isEqualTo(repeated.getBody());
      assertThat(
              jdbc.sql(
                      "select verdict || ' ' || http_status from autra_keyed_exchange"
                          + " where test_run_id = ? and key_value = ? order by seq")
                  .params(RUN.value(), "submission-refused")
                  .query(String.class)
                  .list())
          .containsExactly(
              "FIRST_REQUEST 422",
              "OBJECT_ANSWERED_AS_IT_STANDS 200",
              "OBJECT_ANSWERED_AS_IT_STANDS 200",
              "OBJECT_ANSWERED_AS_IT_STANDS 200");
      assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(2);
      var accepted = object(reverse(RUN, byKey(paid.txId(), "20", "fresh-after-removal")));
      assertThat(accepted.text("status")).contains("ACCEPTED");
      assertThat(
              object(get(RUN, REVERSALS + "/" + accepted.text("id").orElseThrow())).text("status"))
          .contains("COMPLETED");
      assertBalance(RUN, "0");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("0");
      assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND);
      assertThat(count(RUN, EVENTS)).isEqualTo(1);
      assertThat(endpoint.received()).hasSize(1);
    }
  }

  @Test
  void a_fixed_success_answers_the_post_completed_debits_once_and_sends_no_event() {
    Paid paid = paid(RUN, "20");
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      subscribe(RUN, endpoint.url());
      String rule = written(RUN, Map.<String, Object>of("type", "FIXED_SUCCESS"));

      ResponseEntity<String> answer = reverse(RUN, byKey(paid.txId(), "5", "in-the-response"));

      assertThat(answer.getStatusCode().value()).isEqualTo(200);
      var completed = object(answer);
      String id = completed.text("id").orElseThrow();
      assertThat(completed.text("status")).contains("COMPLETED");
      assertThat(completed.text("completedAt")).contains("2026-12-04T10:00:00Z");
      assertThat(completed.text("createdAt")).contains("2026-12-04T10:00:00Z");
      assertThat(get(RUN, REVERSALS + "/" + id).getBody()).isEqualTo(answer.getBody());
      assertThat(ids(list(RUN, "&status=COMPLETED"))).containsExactly(id);
      assertBalance(RUN, "15");
      assertThat(storedBalance(RUN)).isEqualByComparingTo("15");
      var charge = provider.state(RUN, paid.address()).orElseThrow();
      assertThat(charge.normalizedStatus()).isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
      assertThat(charge.ledger().operations())
          .extracting(operation -> operation.kind())
          .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND);
      var state = provider.state(RUN, reversalAddress(id)).orElseThrow();
      assertThat(state.nativeStatus()).isEqualTo("COMPLETED");
      assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.of(AutraIdentity.AUTRA, RUN)).isEmpty();
      assertRefused(
          send(RUN, reversalAddress(id)),
          "This Pix Banking reversal was answered COMPLETED by its POST, which is its"
              + " confirmation, so no pix_reversal.completed follows it.");
      assertThat(
              jdbc.sql(
                      "select answered_completed from autra_banking_pix_reversal where test_run_id"
                          + " = ? and id = ?")
                  .params(RUN.value(), id)
                  .query(Boolean.class)
                  .single())
          .isTrue();

      ResponseEntity<String> repeated = reverse(RUN, byKey(paid.txId(), "5", "in-the-response"));
      assertThat(repeated.getStatusCode().value()).isEqualTo(200);
      assertThat(repeated.getBody()).isEqualTo(answer.getBody());
      assertBalance(RUN, "15");
      assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
      assertThat(count(RUN, EVENTS)).isZero();
      assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isZero();
      assertThat(endpoint.received()).isEmpty();
      assertThat(audited(RUN, rule))
          .filteredOn(record -> "OUTBOUND_RESPONSE".equals(record.get("direction")))
          .hasSize(2)
          .allSatisfy(
              record -> {
                assertThat(record).containsEntry("path", REVERSALS);
                assertThat(record).containsEntry("status", 200);
                assertThat(record).containsEntry("scenarioId", rule);
              });

      forget(RUN, rule);
      var byDefault = object(reverse(RUN, byKey(paid.txId(), "5", "by-default")));
      assertThat(byDefault.text("status")).contains("ACCEPTED");
      assertThat(count(RUN, EVENTS)).isEqualTo(1);
      assertBalance(RUN, "10");
    }
  }

  @Test
  void the_answered_completed_column_refuses_a_reversal_that_does_not_complete_at_acceptance() {
    Paid paid = paid(RUN, "20");
    String later = written(RUN, settling(null));
    String completesLater =
        object(reverse(RUN, byKey(paid.txId(), "5", "later"))).text("id").orElseThrow();
    forget(RUN, later);
    written(RUN, action("TERMINAL_FAILURE", "AM04", null));
    String rejectedAtOnce =
        object(reverse(RUN, byKey(paid.txId(), "5", "rejected"))).text("id").orElseThrow();

    for (String refused : List.of(completesLater, rejectedAtOnce)) {
      assertThatThrownBy(
              () ->
                  jdbc.sql(
                          "update autra_banking_pix_reversal set answered_completed = true where"
                              + " test_run_id = ? and id = ?")
                      .params(RUN.value(), refused)
                      .update())
          .as(refused)
          .isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining("autra_banking_pix_reversal_answered_completed_at_acceptance");
    }
    assertThat(
            jdbc.sql(
                    "select lands_as || ' ' || (lands_at = created_at) from"
                        + " autra_banking_pix_reversal where test_run_id = ? order by created_at,"
                        + " id")
                .param(RUN.value())
                .query(String.class)
                .list())
        .containsExactlyInAnyOrder("COMPLETED false", "REJECTED true");
  }

  @Test
  void the_balance_check_admits_what_a_failure_returned_and_refuses_it_before_the_failure_lands() {
    Paid paid = paid(RUN, "20");
    String rule = written(RUN, settling("AM04"));
    object(reverse(RUN, byKey(paid.txId(), "15", "fails")));
    assertBalance(RUN, "5");
    jdbc.sql("update autra_banking_balance set balance = 16 where test_run_id = ?")
        .param(RUN.value())
        .update();
    forget(RUN, rule);

    assertThat(reverse(RUN, byKey(paid.txId(), "5", "early")).getBody())
        .contains("The account balance does not cover the reversal amount.");
    assertBalance(RUN, "1");

    pinned(RUN, LANDED);
    assertBalance(RUN, "16");
    object(reverse(RUN, byKey(paid.txId(), "16", "returned")));
    assertBalance(RUN, "0");
    assertThat(reverse(RUN, byKey(paid.txId(), "0.01", "more")).getBody())
        .contains("The account balance does not cover the reversal amount.");
    assertThat(storedBalance(RUN)).isEqualByComparingTo("0");
  }

  @Test
  void transport_faults_keep_or_skip_the_reversal_exactly_like_the_charge_post() {
    Paid paid = paid(RUN, "20");
    String lost =
        written(
            RUN,
            Map.<String, Object>of(
                "type", "TRANSPORT_FAULT", "fault", "SERVER_ERROR", "httpStatus", 502));
    String body = byKey(paid.txId(), "5", "lost");
    assertThat(reverse(RUN, body).getStatusCode().value()).isEqualTo(502);
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance(RUN, "15");
    assertThat(
            jdbc.sql(
                    "select fault_kind from autra_keyed_exchange where test_run_id = ? and key_value = 'lost'")
                .param(RUN.value())
                .query(String.class)
                .single())
        .isEqualTo("SERVER_ERROR");
    forget(RUN, lost);
    ResponseEntity<String> retried = reverse(RUN, body);
    assertThat(retried.getStatusCode().value())
        .as("a 5xx after the operation is followed by a 2xx on the retry under the same key")
        .isEqualTo(200);
    var recovered = object(retried);
    assertThat(recovered.text("status")).contains("COMPLETED");
    assertThat(retried.getBody())
        .isEqualTo(get(RUN, REVERSALS + "/" + recovered.text("id").orElseThrow()).getBody());
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);

    written(
        RUN,
        Map.<String, Object>of(
            "type",
            "TRANSPORT_FAULT_INSTEAD_OF_OPERATION",
            "fault",
            "SERVER_ERROR",
            "httpStatus",
            503));
    assertThat(reverse(RUN, byKey(paid.txId(), "5", "instead")).getStatusCode().value())
        .isEqualTo(503);
    assertThat(reverse(RUN, byKey(paid.txId(), "1", "")).getStatusCode().value()).isEqualTo(503);
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertThat(
            jdbc.sql(
                    "select count(*) from autra_keyed_exchange where test_run_id = ? and key_value = 'instead'")
                .param(RUN.value())
                .query(Integer.class)
                .single())
        .isZero();
    assertBalance(RUN, "15");
  }

  @Test
  void a_story_retries_a_reversal_answered_before_the_operation_and_then_lets_it_through() {
    Paid paid = paid(RUN, "20");
    Map<String, Object> instead = new LinkedHashMap<>();
    instead.put("testRunId", RUN.value());
    instead.put("priority", 10);
    instead.put("story", "reversal-retry");
    instead.put("whenState", "Started");
    instead.put("thenState", "retried");
    instead.put("match", Map.of("operation", REVERSE));
    instead.put(
        "action",
        Map.of(
            "type",
            "TRANSPORT_FAULT_INSTEAD_OF_OPERATION",
            "fault",
            "SERVER_ERROR",
            "httpStatus",
            503));
    assertThat(scenario(instead).getStatusCode().value()).isEqualTo(201);
    Map<String, Object> through = new LinkedHashMap<>(instead);
    through.put("whenState", "retried");
    through.remove("thenState");
    through.put("action", Map.of("type", "FIXED_SUCCESS"));
    assertThat(scenario(through).getStatusCode().value()).isEqualTo(201);

    String body = byKey(paid.txId(), "5", "story");
    assertThat(reverse(RUN, body).getStatusCode().value()).isEqualTo(503);
    assertBalance(RUN, "20");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    ResponseEntity<String> created = reverse(RUN, body);
    assertThat(object(created).text("businessKey")).contains("story");
    assertThat(object(created).text("status"))
        .as("the step that lets the call through is a fixed success, answered COMPLETED")
        .contains("COMPLETED");
    assertBalance(RUN, "15");
    assertThat(count(RUN, EVENTS)).isZero();
    assertThat(reverse(RUN, byKey(paid.txId(), "5", "another")).getStatusCode().value())
        .isEqualTo(503);
    assertThat(reverse(RUN, body).getBody()).isEqualTo(created.getBody());
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance(RUN, "15");
  }

  @Test
  void
      a_repeat_of_a_rejected_reversal_answers_it_failed_and_its_trail_row_names_the_deciding_rule() {
    Paid paid = paid(RUN, "20");
    String body = byKey(paid.txId(), "20.01", "over");
    ResponseEntity<String> rejected = reverse(RUN, body);
    assertThat(rejected.getStatusCode().value()).isEqualTo(422);
    String id = idUnder("over");

    String failing = written(RUN, action("TERMINAL_FAILURE", "BACEN_UNAVAILABLE", null));
    ResponseEntity<String> underAFailure = reverse(RUN, body);
    forget(RUN, failing);
    String through = written(RUN, Map.<String, Object>of("type", "FIXED_SUCCESS"));
    ResponseEntity<String> underASuccess = reverse(RUN, body);

    for (ResponseEntity<String> repeat : List.of(underAFailure, underASuccess)) {
      assertThat(repeat.getStatusCode().value()).as(repeat.getBody()).isEqualTo(200);
      assertThat(repeat.getBody()).isEqualTo(get(RUN, REVERSALS + "/" + id).getBody());
      assertThat(object(repeat).text("status")).contains("FAILED");
      assertThat(object(repeat).text("lastError"))
          .contains("The reversals of the original Pix would exceed its amount.");
    }
    for (String rule : List.of(failing, through)) {
      assertThat(audited(RUN, rule))
          .as(rule)
          .filteredOn(record -> "OUTBOUND_RESPONSE".equals(record.get("direction")))
          .singleElement()
          .satisfies(
              record -> {
                assertThat(record).containsEntry("path", REVERSALS);
                assertThat(record).containsEntry("status", 200);
                assertThat(record).containsEntry("scenarioId", rule);
              });
    }
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance(RUN, "20");
  }

  @Test
  void
      every_other_operation_still_refuses_a_settling_rule_and_the_reversal_refuses_a_lowercase_code() {
    for (String operation : provider.vocabulary().operationNames()) {
      Map<String, Object> rule = new LinkedHashMap<>();
      rule.put("testRunId", RUN.value());
      rule.put("match", Map.of("operation", operation));
      rule.put("action", Map.of("type", "PROCESSING_THEN_TERMINAL", "settlesAfterMs", 1000));
      ResponseEntity<String> answer = scenario(rule);
      if (operation.equals(REVERSE)) {
        assertThat(answer.getStatusCode().value()).as(answer.getBody()).isEqualTo(201);
      } else {
        assertThat(answer.getStatusCode().value()).as(operation).isEqualTo(422);
        assertThat(answer.getBody()).contains("match.operation", REVERSE);
      }
    }
    Map<String, Object> lowercase = new LinkedHashMap<>();
    lowercase.put("testRunId", RUN.value());
    lowercase.put("match", Map.of("operation", REVERSE));
    lowercase.put("action", Map.of("type", "TERMINAL_FAILURE", "providerCode", "am04"));
    assertThat(scenario(lowercase).getStatusCode().value()).isEqualTo(422);
    Map<String, Object> onTheCharge = new LinkedHashMap<>(lowercase);
    onTheCharge.put("match", Map.of("operation", "POST " + CHARGES));
    onTheCharge.put("action", Map.of("type", "TERMINAL_FAILURE", "providerCode", "AM04"));
    assertThat(scenario(onTheCharge).getStatusCode().value()).isEqualTo(422);
  }

  @Test
  void a_rule_of_one_run_settles_only_that_runs_reversals_and_reset_removes_them() {
    configure(OTHER, "owner", BANK);
    Paid mine = paid(RUN, "20");
    Paid theirs = paid(OTHER, "20");
    written(RUN, action("TERMINAL_FAILURE", "AM04", null));

    String rejected = object(reverse(RUN, byKey(mine.txId(), "5", "k"))).text("id").orElseThrow();
    String completed =
        object(reverse(OTHER, byKey(theirs.txId(), "5", "k"))).text("id").orElseThrow();

    assertThat(object(get(RUN, REVERSALS + "/" + rejected)).text("status")).contains("REJECTED");
    assertThat(object(get(OTHER, REVERSALS + "/" + completed)).text("status"))
        .contains("COMPLETED");
    assertBalance(RUN, "20");
    assertBalance(OTHER, "15");
    reset(RUN);
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    assertThat(count(OTHER, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance(OTHER, "15");
  }

  @Test
  void a_rule_narrowed_to_one_account_settles_only_that_accounts_reversals() {
    configureTwo();
    Paid owner = paid(RUN, "20");
    String otherBearer = token(RUN, "other");
    String otherKey = pixKeyOf(RUN, OTHER_BANK, otherBearer);
    Paid other = paid(RUN, "other", OTHER_BANK, otherBearer, otherKey, "20");
    written(RUN, action("TERMINAL_FAILURE", "AM04", null), "other");

    String untouched =
        object(reverse(RUN, byKey(owner.txId(), "5", "first"))).text("id").orElseThrow();
    String theirs =
        object(
                as(
                    HttpMethod.POST,
                    REVERSALS,
                    RUN,
                    otherBearer,
                    byKey(OTHER_BANK, other.txId(), "5", "theirs")))
            .text("id")
            .orElseThrow();
    written(RUN, action("TERMINAL_FAILURE", "AM04", null), "owner");
    String settled =
        object(reverse(RUN, byKey(owner.txId(), "5", "second"))).text("id").orElseThrow();

    assertThat(object(get(RUN, REVERSALS + "/" + untouched)).text("status")).contains("COMPLETED");
    assertThat(object(get(RUN, REVERSALS + "/" + settled)).text("status")).contains("REJECTED");
    var rejected = object(as(HttpMethod.GET, REVERSALS + "/" + theirs, RUN, otherBearer, ""));
    assertThat(rejected.text("status")).contains("REJECTED");
    assertThat(rejected.text("lastError")).contains("AM04");
    assertBalance(RUN, "15");
    assertBalance(RUN, "other", "20");
  }

  @Test
  void
      a_reversal_failure_needs_a_rule_naming_the_reversal_and_an_operation_less_code_stays_acquiring() {
    configureWithAnAcquiringIdentity();
    Paid paid = paid(RUN, "20");

    ResponseEntity<String> misspelled = scenario(operationLess("INSUFICIENT_FUNDS"));
    assertThat(misspelled.getStatusCode().value()).as(misspelled.getBody()).isEqualTo(422);
    assertThat(misspelled.getBody()).contains("action.providerCode");

    ResponseEntity<String> anywhere = scenario(operationLess("AUTHORIZER_REJECTED"));
    assertThat(anywhere.getStatusCode().value()).as(anywhere.getBody()).isEqualTo(201);
    String completed =
        object(reverse(RUN, byKey(paid.txId(), "5", "anywhere"))).text("id").orElseThrow();
    assertThat(object(get(RUN, REVERSALS + "/" + completed)).text("status")).contains("COMPLETED");
    assertBalance(RUN, "15");
    ResponseEntity<String> declined =
        request(
            HttpMethod.POST,
            "/v1/acquiring/payments/initialize",
            RUN,
            "{\"documentId\":\"" + DOCUMENT + "\"}");
    assertThat(declined.getStatusCode().is2xxSuccessful()).as(declined.getBody()).isFalse();
    assertThat(declined.getBody()).contains("\"code\":\"AUTHORIZER_REJECTED\"");
    forget(
        RUN,
        AutraJsonReader.objectIn(String.valueOf(anywhere.getBody()))
            .orElseThrow()
            .text("scenarioId")
            .orElseThrow());

    written(RUN, action("TERMINAL_FAILURE", "AM04", null));
    var rejected =
        object(
            get(
                RUN,
                REVERSALS
                    + "/"
                    + object(reverse(RUN, byKey(paid.txId(), "5", "named")))
                        .text("id")
                        .orElseThrow()));
    assertThat(rejected.text("status")).contains("REJECTED");
    assertThat(rejected.text("lastError")).contains("AM04");
    assertBalance(RUN, "15");

    Map<String, Object> acquiringOnTheReversal = new LinkedHashMap<>();
    acquiringOnTheReversal.put("testRunId", RUN.value());
    acquiringOnTheReversal.put("match", Map.of("operation", REVERSE));
    acquiringOnTheReversal.put(
        "action", Map.of("type", "TERMINAL_FAILURE", "providerCode", "AUTHORIZER_REJECTED"));
    ResponseEntity<String> refused = scenario(acquiringOnTheReversal);
    assertThat(refused.getStatusCode().value()).as(refused.getBody()).isEqualTo(422);
    assertThat(refused.getBody())
        .contains("action.providerCode", "answers no failure code AUTHORIZER_REJECTED");
  }

  @Test
  void a_clock_pinned_back_never_returns_money_a_later_reversal_relied_on() {
    Paid paid = paid(RUN, "20");
    String rule = written(RUN, settling("AM04"));
    String failing =
        object(reverse(RUN, byKey(paid.txId(), "20", "fails"))).text("id").orElseThrow();
    forget(RUN, rule);
    repinned(RUN, LANDED);
    String relied =
        object(reverse(RUN, byKey(paid.txId(), "20", "relied"))).text("id").orElseThrow();
    assertThat(object(get(RUN, REVERSALS + "/" + relied)).text("status")).contains("COMPLETED");
    assertThat(storedBalance(RUN)).isEqualByComparingTo("0");

    repinned(RUN, LANDED.minusSeconds(20));

    assertThat(object(get(RUN, REVERSALS + "/" + failing)).text("status")).contains("ACCEPTED");
    assertBalance(RUN, "0");
    assertThat(storedBalance(RUN)).isEqualByComparingTo("0");
    assertThat(reverse(RUN, byKey(paid.txId(), "0.01", "beyond")).getBody())
        .contains("\"code\":\"REVERSAL_REJECTED\"");
    assertThat(releasedAt(failing)).isEqualTo(LANDED);
    assertThat(released(relied)).isFalse();
    assertThat(
            jdbc.sql(
                    "select coalesce(sum(amount), 0) from autra_banking_pix_reversal where test_run_id = ? and (lands_as = 'COMPLETED' or released_at is null)")
                .param(RUN.value())
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("20");
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_banking_pix_reversal set released_at = lands_at where test_run_id = ? and id = ?")
                    .params(RUN.value(), relied)
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_banking_pix_reversal set released_at = lands_at - interval '1 microsecond' where test_run_id = ? and id = ?")
                    .params(RUN.value(), failing)
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void a_refused_reversal_post_still_releases_a_landed_failure_for_good() {
    Paid paid = paid(RUN, "20");
    String rule = written(RUN, settling("AM04"));
    String failing =
        object(reverse(RUN, byKey(paid.txId(), "20", "fails"))).text("id").orElseThrow();
    forget(RUN, rule);
    repinned(RUN, LANDED);

    ResponseEntity<String> missing =
        reverse(RUN, byKey("UNKNOWNUNKNOWNUNKNOWNUNKNO", "1", "missing"));

    assertThat(missing.getStatusCode().value()).as(missing.getBody()).isEqualTo(404);
    assertThat(missing.getBody()).contains("ORIGINAL_NOT_FOUND");
    repinned(RUN, LANDED.minusSeconds(20));
    assertThat(object(get(RUN, REVERSALS + "/" + failing)).text("status")).contains("ACCEPTED");
    assertBalance(RUN, "20");
    assertThat(storedBalance(RUN)).isEqualByComparingTo("20");
    assertThat(releasedAt(failing)).isEqualTo(LANDED);
  }

  @Test
  void a_release_is_set_once_from_null_and_never_reset_or_moved() {
    Paid paid = paid(RUN, "20");
    String rule = written(RUN, settling("AM04"));
    String failing =
        object(reverse(RUN, byKey(paid.txId(), "20", "fails"))).text("id").orElseThrow();
    forget(RUN, rule);
    assertThat(released(failing)).isFalse();

    assertThat(
            jdbc.sql(
                    "update autra_banking_pix_reversal set released_at = lands_at where test_run_id = ? and id = ?")
                .params(RUN.value(), failing)
                .update())
        .isEqualTo(1);
    assertThat(releasedAt(failing)).isEqualTo(LANDED);
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_banking_pix_reversal set released_at = null where test_run_id = ? and id = ?")
                    .params(RUN.value(), failing)
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_banking_pix_reversal set released_at = released_at + interval '1 second' where test_run_id = ? and id = ?")
                    .params(RUN.value(), failing)
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(
            jdbc.sql(
                    "update autra_banking_pix_reversal set description = 'kept' where test_run_id = ? and id = ?")
                .params(RUN.value(), failing)
                .update())
        .isEqualTo(1);
    assertThat(releasedAt(failing)).isEqualTo(LANDED);
  }

  @Test
  void a_released_failure_beside_a_pending_one_keeps_the_balance_and_the_sum_right_on_any_clock() {
    Paid paid = paid(RUN, "20");
    paid(RUN, "100");
    String first = written(RUN, settling("AM04"));
    String landsFirst =
        object(reverse(RUN, byKey(paid.txId(), "8", "first"))).text("id").orElseThrow();
    forget(RUN, first);
    String second = written(RUN, action("PROCESSING_THEN_TERMINAL", "AM04", 60_000L));
    String landsSecond =
        object(reverse(RUN, byKey(paid.txId(), "5", "second"))).text("id").orElseThrow();
    forget(RUN, second);

    assertBalance(RUN, "107");
    assertHeadroom(paid, "7");

    repinned(RUN, LANDED);
    assertBalance(RUN, "115");
    assertHeadroom(paid, "15");
    assertThat(released(landsFirst)).isTrue();
    assertThat(released(landsSecond)).isFalse();

    repinned(RUN, NOW.plusSeconds(10));
    assertThat(object(get(RUN, REVERSALS + "/" + landsFirst)).text("status")).contains("ACCEPTED");
    assertBalance(RUN, "115");
    assertHeadroom(paid, "15");

    repinned(RUN, NOW.plusSeconds(60));
    assertBalance(RUN, "120");
    assertHeadroom(paid, "20");
    assertThat(released(landsSecond)).isTrue();

    repinned(RUN, NOW.plusSeconds(10));
    assertThat(object(get(RUN, REVERSALS + "/" + landsSecond)).text("status")).contains("ACCEPTED");
    assertBalance(RUN, "120");
    assertHeadroom(paid, "20");
    String full = object(reverse(RUN, byKey(paid.txId(), "20", "full"))).text("id").orElseThrow();
    assertThat(object(get(RUN, REVERSALS + "/" + full)).text("status")).contains("COMPLETED");
    assertBalance(RUN, "100");
    assertThat(storedBalance(RUN)).isEqualByComparingTo("100");
    assertHeadroom(paid, "0");
  }

  private void assertHeadroom(Paid paid, String headroom) {
    BigDecimal room = new BigDecimal(headroom);
    if (room.signum() > 0) {
      ResponseEntity<String> within = probed(paid, room.toPlainString());
      assertThat(within.getStatusCode().value()).as(within.getBody()).isEqualTo(503);
    }
    ResponseEntity<String> beyond = probed(paid, room.add(new BigDecimal("0.01")).toPlainString());
    assertThat(beyond.getStatusCode().value()).as(beyond.getBody()).isEqualTo(422);
    assertThat(beyond.getBody()).contains("\"code\":\"REVERSAL_REJECTED\"");
  }

  private ResponseEntity<String> probed(Paid paid, String amount) {
    String probe =
        written(
            RUN,
            Map.<String, Object>of(
                "type",
                "TRANSPORT_FAULT_INSTEAD_OF_OPERATION",
                "fault",
                "SERVER_ERROR",
                "httpStatus",
                503));
    ResponseEntity<String> answer = reverse(RUN, byKey(paid.txId(), amount, ""));
    forget(RUN, probe);
    return answer;
  }

  private Instant releasedAt(String id) {
    return jdbc.sql(
            "select released_at from autra_banking_pix_reversal where test_run_id = ? and id = ?")
        .params(RUN.value(), id)
        .query(OffsetDateTime.class)
        .single()
        .toInstant();
  }

  private String idUnder(String businessKey) {
    return jdbc.sql(
            "select id from autra_banking_pix_reversal where test_run_id = ? and business_key = ?")
        .params(RUN.value(), businessKey)
        .query(String.class)
        .single();
  }

  private boolean released(String id) {
    return jdbc.sql(
            "select released_at is not null from autra_banking_pix_reversal where test_run_id = ? and id = ?")
        .params(RUN.value(), id)
        .query(Boolean.class)
        .single();
  }

  private void repinned(TestRunId run, Instant now) {
    http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                run.value(),
                "clock",
                Map.of("fixedNow", now.toString()),
                "accounts",
                List.of(account("owner", BANK))))
        .retrieve()
        .toBodilessEntity();
    bearers.put(run, token(run, "owner"));
  }

  private static Map<String, Object> operationLess(String providerCode) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("testRunId", RUN.value());
    rule.put("priority", 10);
    rule.put("match", Map.of("merchantId", "owner"));
    rule.put("action", Map.of("type", "TERMINAL_FAILURE", "providerCode", providerCode));
    return rule;
  }

  private List<Map<String, Object>> audited(TestRunId run, String scenarioId) {
    return http.get()
        .uri("/__simulator/autra/audit?testRunId=" + run.value() + "&scenarioId=" + scenarioId)
        .retrieve()
        .body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
  }

  private record Paid(String txId, String address) {}

  private Map<String, Object> settling(String providerCode) {
    return action("PROCESSING_THEN_TERMINAL", providerCode, 30_000L);
  }

  private static Map<String, Object> action(String type, String providerCode, Long settlesAfterMs) {
    Map<String, Object> action = new LinkedHashMap<>();
    action.put("type", type);
    if (providerCode != null) {
      action.put("providerCode", providerCode);
    }
    if (settlesAfterMs != null) {
      action.put("settlesAfterMs", settlesAfterMs);
    }
    return action;
  }

  private String written(TestRunId run, Map<String, Object> action) {
    return written(run, action, "owner");
  }

  private String written(TestRunId run, Map<String, Object> action, String merchantId) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("testRunId", run.value());
    rule.put("priority", 10);
    rule.put("match", Map.of("operation", REVERSE, "merchantId", merchantId));
    rule.put("action", action);
    ResponseEntity<String> answer = scenario(rule);
    assertThat(answer.getStatusCode().value()).as(answer.getBody()).isEqualTo(201);
    return AutraJsonReader.objectIn(String.valueOf(answer.getBody()))
        .orElseThrow()
        .text("scenarioId")
        .orElseThrow();
  }

  private ResponseEntity<String> scenario(Map<String, Object> rule) {
    return http.post()
        .uri("/__simulator/autra/scenarios")
        .contentType(MediaType.APPLICATION_JSON)
        .body(rule)
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private void forget(TestRunId run, String scenarioId) {
    http.delete()
        .uri("/__simulator/autra/scenarios/" + scenarioId + "?testRunId=" + run.value())
        .retrieve()
        .toBodilessEntity();
  }

  private void assertRefused(ResponseEntity<String> answer, String message) {
    assertThat(answer.getStatusCode().is4xxClientError()).as(answer.getBody()).isTrue();
    assertThat(answer.getBody()).contains(message);
  }

  private String storedEvent(TestRunId run) {
    return jdbc.sql("select body from " + EVENTS + " where test_run_id = ?")
        .param(run.value())
        .query(String.class)
        .single();
  }

  private void pinned(TestRunId run, Instant now) {
    clock.pin(run, now);
    bearers.put(run, token(run, "owner"));
  }

  private Paid paid(TestRunId run, String amount) {
    return paid(run, "owner", BANK, bearers.get(run), pixKeys.get(run), amount);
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
    return new Paid(created.text("txId").orElseThrow(), address);
  }

  private static String byKey(String txId, String amount, String key) {
    return byKey(BANK, txId, amount, key);
  }

  private static String byKey(String bank, String txId, String amount, String key) {
    return "{\"accountUuid\":\""
        + bank
        + "\",\"originalBusinessKey\":\""
        + txId
        + "\",\"amount\":"
        + amount
        + ",\"reason\":\"REFUND\""
        + (key.isEmpty() ? "" : ",\"idempotencyKey\":\"" + key + "\"")
        + "}";
  }

  private void subscribe(TestRunId run, String url) {
    object(
        request(
            HttpMethod.PUT,
            SUBSCRIPTION,
            run,
            "{\"url\":\""
                + url
                + "\",\"secret\":\""
                + "s".repeat(32)
                + "\",\"eventTypes\":[\"*\"]}"));
  }

  private ResponseEntity<String> send(TestRunId run, String address) {
    return http.post()
        .uri("/__simulator/autra/webhooks")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", run.value(), "providerObjectId", address, "operation", "SEND"))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private List<String> ids(ResponseEntity<String> listed) {
    assertThat(listed.getStatusCode().value()).as(listed.getBody()).isEqualTo(200);
    List<String> found = new ArrayList<>();
    var items =
        (AutraJson.JsonArray)
            AutraJsonReader.objectIn(String.valueOf(listed.getBody()))
                .orElseThrow()
                .member("items");
    for (AutraJson item : items.elements()) {
      found.add(((AutraJson.JsonObject) item).text("id").orElseThrow());
    }
    return found;
  }

  private void assertBalance(TestRunId run, String expected) {
    assertBalance(run, "owner", expected);
  }

  private void assertBalance(TestRunId run, String owner, String expected) {
    var response =
        AutraJsonReader.objectIn(
                http.get()
                    .uri(
                        "/__simulator/autra/accounts/"
                            + owner
                            + "/balance?testRunId="
                            + run.value())
                    .retrieve()
                    .body(String.class))
            .orElseThrow();
    assertThat(new BigDecimal(response.number("balance").orElseThrow()))
        .isEqualByComparingTo(expected);
  }

  private BigDecimal storedBalance(TestRunId run) {
    return jdbc.sql("select balance from autra_banking_balance where test_run_id = ?")
        .param(run.value())
        .query(BigDecimal.class)
        .single();
  }

  private int count(TestRunId run, String table) {
    return jdbc.sql("select count(*) from " + table + " where test_run_id = ?")
        .param(run.value())
        .query(Integer.class)
        .single();
  }

  private static String chargeAddress(String owner, String bank, String id) {
    return "pix-banking:charge:" + encoded(owner) + ":" + encoded(bank) + ":" + encoded(id);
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

  private ResponseEntity<String> list(TestRunId run, String filters) {
    return get(run, REVERSALS + "?accountUuid=" + BANK + filters);
  }

  private ResponseEntity<String> request(
      HttpMethod method, String path, TestRunId run, String body) {
    return as(method, path, run, bearers.get(run), body);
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

  private void configureTwo() {
    http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                RUN.value(),
                "clock",
                Map.of("fixedNow", NOW.toString()),
                "accounts",
                List.of(account("owner", BANK), account("other", OTHER_BANK))))
        .retrieve()
        .toBodilessEntity();
    bearers.put(RUN, token(RUN, "owner"));
    pixKeys.put(
        RUN,
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + BANK + "/pix-keys",
                    RUN,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow());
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

  private void configureWithAnAcquiringIdentity() {
    Map<String, Object> account = new LinkedHashMap<>(account("owner", BANK));
    @SuppressWarnings("unchecked")
    Map<String, String> configuration =
        new LinkedHashMap<>((Map<String, String>) account.get("configuration"));
    configuration.put("documentId", DOCUMENT);
    account.put("configuration", configuration);
    http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "testRunId",
                RUN.value(),
                "clock",
                Map.of("fixedNow", NOW.toString()),
                "accounts",
                List.of(account)))
        .retrieve()
        .toBodilessEntity();
    bearers.put(RUN, token(RUN, "owner"));
  }

  private void configure(TestRunId run, String owner, String bank) {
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
                List.of(account(owner, bank))))
        .retrieve()
        .toBodilessEntity();
    bearers.put(run, token(run, owner));
    pixKeys.put(
        run,
        object(
                request(
                    HttpMethod.POST,
                    "/v1/banking/accounts/" + bank + "/pix-keys",
                    run,
                    "{\"type\":\"EVP\"}"))
            .text("value")
            .orElseThrow());
  }

  private static Map<String, Object> account(String owner, String bank) {
    return Map.of(
        "accountId",
        owner,
        "configuration",
        Map.of(
            "clientId",
            "reversal-scenario-" + owner,
            "clientSecret",
            "synthetic-reversal-scenario-secret",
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
                    AutraWire.basic(
                        "reversal-scenario-" + owner, "synthetic-reversal-scenario-secret"))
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
