package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.clock.FixedTimes;
import dev.marcinromanowski.pspsim.kernel.money.OperationKind;
import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfiguration;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectPage;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectQuery;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class AutraBankingReversalsIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-reversal-it");
  private static final TestRunId OTHER = TestRunId.of("autra-reversal-other-it");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String OTHER_BANK = "550e8400-e29b-41d4-a716-446655440001";
  private static final String CHARGES = "/v1/banking/pix/charges/immediate";
  private static final String REVERSALS = "/v1/banking/pix/reversals";
  private static final String UUID_V4 =
      "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @Autowired private AutraProvider provider;
  @Autowired private FixedTimes clock;
  @Autowired private ObjectMapper json;
  private RestClient http;
  private String bearer;
  private String pixKey;
  private int charges;

  @BeforeEach
  void setup() {
    http = RestClient.create("http://localhost:" + port);
    configure(RUN);
    bearer = token(RUN, "owner");
    pixKey = pixKey(RUN, bearer, BANK);
  }

  @AfterEach
  void resetRuns() {
    reset(RUN);
    reset(OTHER);
  }

  @Test
  void partial_reversals_debit_the_balance_answer_accepted_and_read_completed() {
    Paid paid = paid("20.00");
    ResponseEntity<String> first =
        reverse(
            "{\"accountUuid\":\""
                + BANK
                + "\",\"originalEndToEnd\":\""
                + paid.endToEnd()
                + "\",\"amount\":5.50,\"reason\":\"REFUND\",\"idempotencyKey\":\"refund-order-123\"}");
    var accepted = object(first);
    String id = accepted.text("id").orElseThrow();
    assertThat(first.getBody())
        .isEqualTo(
            "{\"id\":\""
                + id
                + "\",\"accountUuid\":\""
                + BANK
                + "\",\"originalBusinessKey\":\""
                + paid.txId()
                + "\",\"businessKey\":\"refund-order-123\",\"amount\":5.50,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\"}");
    assertBalance("14.50");
    ResponseEntity<String> read = get(REVERSALS + "/" + id);
    assertThat(read.getBody())
        .isEqualTo(
            String.valueOf(first.getBody())
                .replace("\"ACCEPTED\"", "\"COMPLETED\"")
                .replace("}", ",\"completedAt\":\"2026-12-04T10:00:00Z\"}"));
    assertThat(get(REVERSALS + "/" + id + "?accountUuid=" + BANK).getBody())
        .isEqualTo(read.getBody());

    var second =
        object(
            reverse(
                "{\"accountUuid\":\""
                    + BANK
                    + "\",\"originalBusinessKey\":\""
                    + paid.txId()
                    + "\",\"amount\":14.5,\"reason\":\"WITHDRAW_ERROR\",\"description\":\"wrong\"}"));
    assertThat(second.text("businessKey").orElseThrow()).matches(UUID_V4);
    assertThat(second.text("description")).contains("wrong");
    assertThat(second.text("dockReasonCode")).contains("SL02");
    assertBalance("0");
    assertThat(
            reverse(
                    "{\"accountUuid\":\""
                        + BANK
                        + "\",\"originalBusinessKey\":\""
                        + paid.txId()
                        + "\",\"amount\":0.01,\"reason\":\"REFUND\"}")
                .getBody())
        .contains("\"code\":\"REVERSAL_REJECTED\"");
    assertThat(count(RUN, "autra_banking_pix_reversal"))
        .as("the rejected reversal is stored beside the two accepted ones")
        .isEqualTo(3);

    assertThat(object(get("/v1/banking/pix/charges/" + paid.id())).text("status"))
        .contains("COMPLETED");
    ProviderObjectState charge = provider.state(RUN, paid.address()).orElseThrow();
    assertThat(charge.normalizedStatus()).isEqualTo(NormalizedStatus.REFUNDED);
    assertThat(charge.ledger().operations())
        .extracting(operation -> operation.kind())
        .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND, OperationKind.REFUND);
    ProviderObjectState reversal = provider.state(RUN, reversalAddress(id)).orElseThrow();
    assertThat(reversal.nativeStatus()).isEqualTo("COMPLETED");
    assertThat(reversal.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(reversal.relatedObjects()).containsEntry("originalCharge", paid.address());
  }

  @Test
  void a_partial_reversal_leaves_the_charge_partially_refunded() {
    Paid paid = paid("20");
    object(reverse(byBusinessKey(paid, "5", "MED_FRAUD")));
    assertThat(provider.state(RUN, paid.address()).orElseThrow().normalizedStatus())
        .isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
  }

  @Test
  void exact_cents_with_trailing_zeros_reverse_once_and_subcent_amounts_move_no_money() {
    Paid paid = paid("20.000");

    ResponseEntity<String> invalid = reverse(byBusinessKey(paid, "0.001", "REFUND"));

    assertThat(invalid.getStatusCode().value()).isEqualTo(400);
    assertThat(invalid.getBody()).contains("INVALID_AMOUNT");
    assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
        .extracting(operation -> operation.kind())
        .containsExactly(OperationKind.CAPTURE);
    assertBalance("20");

    String id =
        object(reverseWithHeader(byBusinessKey(paid, "0.0100", "REFUND"), "exact-cent"))
            .text("id")
            .orElseThrow();
    ResponseEntity<String> replay =
        reverseWithHeader(byBusinessKey(paid, "0.01", "REFUND"), "exact-cent");

    assertThat(replay.getBody()).isEqualTo(get(REVERSALS + "/" + id).getBody());
    assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
        .extracting(operation -> operation.kind())
        .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND);
    assertBalance("19.99");
  }

  @Test
  void reads_refuse_another_account_a_malformed_id_and_a_missing_id_alike() {
    Paid paid = paid("20");
    String id = object(reverse(byBusinessKey(paid, "5", "REFUND"))).text("id").orElseThrow();
    String otherBearer = token(RUN, "other");
    for (ResponseEntity<String> refused :
        List.of(
            get(REVERSALS + "/" + id + "?accountUuid=" + OTHER_BANK),
            get(REVERSALS + "/" + id + "?accountUuid="),
            get(REVERSALS + "/not-a-uuid"),
            get(REVERSALS + "/550e8400-e29b-41d4-a716-446655449999"),
            request(HttpMethod.GET, REVERSALS + "/" + id, RUN, otherBearer, ""))) {
      assertThat(refused.getStatusCode().value()).isEqualTo(404);
      assertThat(refused.getBody())
          .isEqualTo(
              "{\"errors\":[{\"code\":\"REVERSAL_NOT_FOUND\",\"msg\":\"Reversal not found.\"}]}");
    }
    assertThat(
            request(HttpMethod.GET, REVERSALS + "/" + id, RUN, "invalid", "")
                .getStatusCode()
                .value())
        .isEqualTo(401);
  }

  @Test
  void the_original_reference_follows_precedence_and_an_unmodelled_received_id_is_not_found() {
    Paid paid = paid("20");
    Paid another = paid("30");
    String required =
        reverse("{\"accountUuid\":\"" + BANK + "\",\"amount\":1,\"reason\":\"REFUND\"}").getBody();
    assertThat(required).contains("ORIGINAL_REQUIRED");
    ResponseEntity<String> receivedOnly =
        reverse(
            "{\"accountUuid\":\""
                + BANK
                + "\",\"originalReceivedId\":\"anything\",\"amount\":1,\"reason\":\"REFUND\"}");
    assertThat(receivedOnly.getStatusCode().value()).isEqualTo(404);
    assertThat(receivedOnly.getBody()).contains("ORIGINAL_NOT_FOUND");
    ResponseEntity<String> receivedBesideEndToEnd =
        reverse(
            "{\"accountUuid\":\""
                + BANK
                + "\",\"originalReceivedId\":\"anything\",\"originalEndToEnd\":\""
                + paid.endToEnd()
                + "\",\"amount\":1,\"reason\":\"REFUND\"}");
    assertThat(receivedBesideEndToEnd.getStatusCode().value()).isEqualTo(404);
    assertThat(receivedBesideEndToEnd.getBody()).contains("ORIGINAL_NOT_FOUND");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    assertBalance("50");
    var byEndToEnd =
        object(
            reverse(
                "{\"accountUuid\":\""
                    + BANK
                    + "\",\"originalEndToEnd\":\""
                    + paid.endToEnd()
                    + "\",\"amount\":1,\"reason\":\"REFUND\"}"));
    assertThat(byEndToEnd.text("originalBusinessKey")).contains(paid.txId());
    assertThat(byEndToEnd.has("originalReceivedId")).isFalse();
    var byBusinessKey =
        object(
            reverse(
                "{\"accountUuid\":\""
                    + BANK
                    + "\",\"originalBusinessKey\":\""
                    + another.txId()
                    + "\",\"originalReceivedId\":\"anything\",\"originalEndToEnd\":\""
                    + paid.endToEnd()
                    + "\",\"amount\":1,\"reason\":\"REFUND\"}"));
    assertThat(byBusinessKey.text("originalBusinessKey")).contains(another.txId());
    String unpaid = object(post(charge("7", nextKey()))).text("txId").orElseThrow();
    for (String missing : List.of(unpaid, "UNKNOWNKEYUNKNOWNKEYUNKNOWNKEY")) {
      ResponseEntity<String> notFound =
          reverse(
              "{\"accountUuid\":\""
                  + BANK
                  + "\",\"originalBusinessKey\":\""
                  + missing
                  + "\",\"amount\":1,\"reason\":\"REFUND\"}");
      assertThat(notFound.getStatusCode().value()).isEqualTo(404);
      assertThat(notFound.getBody()).contains("ORIGINAL_NOT_FOUND");
    }
  }

  @Test
  void each_reason_window_closes_at_its_day_boundary_of_the_run_clock() {
    Paid paid = paid("20");
    Instant refundEnd = NOW.plus(Duration.ofDays(90));
    Instant medEnd = NOW.plus(Duration.ofDays(80));
    pinned(medEnd.minusNanos(1000));
    object(reverse(byBusinessKey(paid, "1", "MED_OPERATIONAL")));
    pinned(medEnd);
    for (String med : List.of("MED_OPERATIONAL", "MED_FRAUD")) {
      ResponseEntity<String> closed = reverse(byBusinessKey(paid, "1", med));
      assertThat(closed.getStatusCode().value()).isEqualTo(409);
      assertThat(closed.getBody()).contains("MED_WINDOW_EXPIRED");
    }
    object(reverse(byBusinessKey(paid, "1", "REFUND")));
    pinned(refundEnd.minusNanos(1000));
    object(reverse(byBusinessKey(paid, "1", "REFUND")));
    pinned(refundEnd);
    ResponseEntity<String> closed = reverse(byBusinessKey(paid, "1", "REFUND"));
    assertThat(closed.getStatusCode().value()).isEqualTo(409);
    assertThat(closed.getBody()).contains("REFUND_WINDOW_EXPIRED");
    pinned(NOW.plus(Duration.ofDays(4000)));
    object(reverse(byBusinessKey(paid, "1", "WITHDRAW_ERROR")));
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(4);
  }

  @Test
  void a_key_answers_its_reversal_now_whatever_the_body_says_and_header_and_body_must_agree() {
    Paid paid = paid("20");
    String body = byBusinessKey(paid, "2", "REFUND").replace("}", ",\"idempotencyKey\":\"k-1\"}");
    ResponseEntity<String> first = reverse(body);
    assertThat(object(first).text("status")).contains("ACCEPTED");
    String id = idUnder("k-1");
    pinned(NOW.plusSeconds(3600));
    String current =
        "{\"id\":\""
            + id
            + "\",\"accountUuid\":\""
            + BANK
            + "\",\"originalBusinessKey\":\""
            + paid.txId()
            + "\",\"businessKey\":\"k-1\",\"amount\":2,\"currency\":\"BRL\","
            + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\","
            + "\"createdAt\":\"2026-12-04T10:00:00Z\",\"completedAt\":\"2026-12-04T10:00:00Z\"}";
    ResponseEntity<String> replay = reverse(body);
    assertThat(replay.getStatusCode().value()).isEqualTo(200);
    assertThat(replay.getBody()).isEqualTo(current);
    assertThat(replay.getBody()).isEqualTo(get(REVERSALS + "/" + id).getBody());
    assertThat(reverseWithHeader(byBusinessKey(paid, "2.00", "REFUND"), "k-1").getBody())
        .isEqualTo(current);
    ResponseEntity<String> otherBody =
        reverse(
            body.replace("\"amount\":2", "\"amount\":30")
                .replace("REFUND", "MED_FRAUD")
                .replace(paid.txId(), "NOTAPAIDCHARGEOFTHISACCOUNT"));
    assertThat(otherBody.getStatusCode().value())
        .as("the body is not compared, and a key a reversal holds answers that reversal")
        .isEqualTo(200);
    assertThat(otherBody.getBody()).isEqualTo(current);
    ResponseEntity<String> disagreeing = reverseWithHeader(body, "k-2");
    assertThat(disagreeing.getStatusCode().value()).isEqualTo(400);
    assertThat(disagreeing.getBody()).contains("INVALID_IDEMPOTENCY_KEY");
    assertThat(reverseWithHeader(body, "k-1").getBody()).isEqualTo(current);
    String longest = "k".repeat(255);
    assertThat(
            object(reverseWithHeader(byBusinessKey(paid, "1", "REFUND"), longest))
                .text("businessKey"))
        .contains(longest);
    for (ResponseEntity<String> invalid :
        List.of(
            reverseWithHeader(byBusinessKey(paid, "1", "REFUND"), "k".repeat(256)),
            reverseWithHeader(byBusinessKey(paid, "1", "REFUND"), " "),
            reverse(
                byBusinessKey(paid, "1", "REFUND").replace("}", ",\"idempotencyKey\":\"\"}")))) {
      assertThat(invalid.getStatusCode().value()).isEqualTo(400);
      assertThat(invalid.getBody()).contains("INVALID_IDEMPOTENCY_KEY");
    }
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(2);
    assertBalance("17");
    assertThat(count(RUN, "autra_banking_pix_reversal_event")).isEqualTo(2);
    assertThat(
            jdbc.sql(
                    "select verdict || ' ' || http_status from autra_keyed_exchange where test_run_id = ? and operation = ? order by arrival, seq")
                .params(RUN.value(), "POST " + REVERSALS)
                .query(String.class)
                .list())
        .containsExactly(
            "FIRST_REQUEST 200",
            "OBJECT_ANSWERED_AS_IT_STANDS 200",
            "OBJECT_ANSWERED_AS_IT_STANDS 200",
            "OBJECT_ANSWERED_AS_IT_STANDS 200",
            "OBJECT_ANSWERED_AS_IT_STANDS 200",
            "FIRST_REQUEST 200");
  }

  @Test
  void
      a_reversal_the_balance_cannot_cover_is_answered_422_and_read_failed_wherever_reversals_are() {
    Paid paid = paid("20");
    jdbc.sql("update autra_banking_balance set balance = 3 where test_run_id = ?")
        .param(RUN.value())
        .update();
    String body =
        byBusinessKey(paid, "5", "REFUND").replace("}", ",\"idempotencyKey\":\"short-1\"}");

    ResponseEntity<String> rejected = reverse(body);

    assertThat(rejected.getStatusCode().value()).isEqualTo(422);
    assertThat(rejected.getBody())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The account balance does"
                + " not cover the reversal amount.\"}]}");
    String id = idUnder("short-1");
    assertThat(get(REVERSALS + "/" + id).getBody())
        .isEqualTo(
            "{\"id\":\""
                + id
                + "\",\"accountUuid\":\""
                + BANK
                + "\",\"originalBusinessKey\":\""
                + paid.txId()
                + "\",\"businessKey\":\"short-1\",\"amount\":5,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\","
                + "\"lastError\":\"The account balance does not cover the reversal amount.\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\",\"failedAt\":\"2026-12-04T10:00:00Z\"}");
    assertThat(ids(list("?accountUuid=" + BANK + "&status=FAILED"))).containsExactly(id);
    assertThat(ids(list("?accountUuid=" + BANK + "&status=ACCEPTED"))).isEmpty();
    ProviderObjectState state = provider.state(RUN, reversalAddress(id)).orElseThrow();
    assertThat(state.nativeStatus()).isEqualTo("FAILED");
    assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
    assertThat(state.relatedObjects())
        .containsEntry("lastError", "The account balance does not cover the reversal amount.")
        .containsEntry("originalCharge", paid.address());
    var page = (ProviderObjectPage.Listed) provider.objects(new ProviderObjectQuery(RUN, null, 5));
    assertThat(page.objects())
        .extracting(object -> object.providerObjectId())
        .containsExactly(reversalAddress(id), paid.address());
    ProviderObjectState charge = provider.state(RUN, paid.address()).orElseThrow();
    assertThat(charge.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(charge.ledger().operations())
        .extracting(operation -> operation.kind())
        .containsExactly(OperationKind.CAPTURE);
    assertBalance("3");
    assertThat(count(RUN, "autra_banking_pix_reversal_event")).isZero();
    assertThat(
            jdbc.sql(
                    "select provider_object_id from simulator_audit_record where test_run_id = ? and path = ? and direction = 'OUTBOUND_RESPONSE' and http_status = 422")
                .params(RUN.value(), REVERSALS)
                .query(String.class)
                .list())
        .as("the trail row of the rejection names the reversal it stored")
        .containsExactly(reversalAddress(id));

    jdbc.sql("update autra_banking_balance set balance = 20 where test_run_id = ?")
        .param(RUN.value())
        .update();
    ResponseEntity<String> replay = reverse(body);
    ResponseEntity<String> otherBody = reverse(body.replace("\"amount\":5", "\"amount\":4"));

    assertThat(replay.getStatusCode().value())
        .as("a repeat answers the FAILED reversal even where the balance would now cover it")
        .isEqualTo(200);
    assertThat(replay.getBody()).isEqualTo(get(REVERSALS + "/" + id).getBody());
    assertThat(object(replay).text("status")).contains("FAILED");
    assertThat(object(replay).text("lastError"))
        .contains("The account balance does not cover the reversal amount.");
    assertThat(object(replay).text("failedAt")).contains("2026-12-04T10:00:00Z");
    assertThat(otherBody.getStatusCode().value()).isEqualTo(200);
    assertThat(otherBody.getBody()).isEqualTo(replay.getBody());
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance("20");
    assertThat(
            jdbc.sql(
                    "select verdict || ' ' || http_status || ' ' || provider_object_id from autra_keyed_exchange where test_run_id = ? and key_value = 'short-1' order by seq")
                .param(RUN.value())
                .query(String.class)
                .list())
        .containsExactly(
            "FIRST_REQUEST 422 " + reversalAddress(id),
            "OBJECT_ANSWERED_AS_IT_STANDS 200 " + reversalAddress(id),
            "OBJECT_ANSWERED_AS_IT_STANDS 200 " + reversalAddress(id));
    assertThat(
            jdbc.sql(
                    "select http_status from simulator_audit_record where test_run_id = ? and method = 'POST' and path = ? and direction = 'OUTBOUND_RESPONSE' order by seq")
                .params(RUN.value(), REVERSALS)
                .query(Integer.class)
                .list())
        .containsExactly(422, 200, 200);

    reset(RUN);
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
  }

  @Test
  void a_rejection_above_the_remaining_value_never_counts_toward_the_sum_nor_holds_the_balance() {
    Paid paid = paid("20");
    pinned(NOW.plusSeconds(60));
    object(reverse(byBusinessKey(paid, "15", "REFUND")));
    ResponseEntity<String> rejected = reverse(byBusinessKey(paid, "6", "REFUND"));
    assertThat(rejected.getStatusCode().value()).isEqualTo(422);
    assertThat(rejected.getBody())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The reversals of the"
                + " original Pix would exceed its amount.\"}]}");
    String keyless =
        jdbc.sql(
                "select business_key from autra_banking_pix_reversal where test_run_id = ? and lands_as = 'FAILED'")
            .param(RUN.value())
            .query(String.class)
            .single();
    assertThat(keyless).matches(UUID_V4);
    assertThat(
            jdbc.sql(
                    "select verdict || ' ' || http_status from autra_keyed_exchange where test_run_id = ? and key_value = ?")
                .params(RUN.value(), keyless)
                .query(String.class)
                .list())
        .containsExactly("FIRST_REQUEST 422");
    assertThat(
            jdbc.sql(
                    "select released_at = created_at and lands_at = created_at from autra_banking_pix_reversal where test_run_id = ? and lands_as = 'FAILED'")
                .param(RUN.value())
                .query(Boolean.class)
                .single())
        .as("a rejection is stored landed and released at its creation")
        .isTrue();
    assertBalance("5");

    pinned(NOW.plusSeconds(30));

    assertBalance("5");
    var last = object(reverse(byBusinessKey(paid, "5", "REFUND")));
    assertThat(last.text("status"))
        .as("the rejected amount neither caps the remainder nor holds the balance read before it")
        .contains("ACCEPTED");
    assertBalance("0");
    pinned(NOW.plusSeconds(60));
    assertThat(provider.state(RUN, paid.address()).orElseThrow().ledger().operations())
        .extracting(operation -> operation.kind())
        .containsExactly(OperationKind.CAPTURE, OperationKind.REFUND, OperationKind.REFUND);
  }

  @Test
  void parallel_reversals_of_one_receipt_never_exceed_its_amount() throws Exception {
    Paid paid = paid("20");
    List<ResponseEntity<String>> answers =
        inParallel(8, i -> reverse(byBusinessKey(paid, "5", "REFUND")));
    assertThat(answers.stream().filter(answer -> answer.getStatusCode().value() == 200)).hasSize(4);
    assertThat(answers)
        .filteredOn(answer -> answer.getStatusCode().value() == 422)
        .hasSize(4)
        .allSatisfy(
            answer ->
                assertThat(answer.getBody())
                    .isEqualTo(
                        "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The reversals"
                            + " of the original Pix would exceed its amount.\"}]}"));
    assertBalance("0");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(8);
    assertThat(ids(list("?accountUuid=" + BANK + "&status=FAILED"))).hasSize(4);
  }

  @Test
  void parallel_reversals_of_two_receipts_never_overdraw_one_balance() throws Exception {
    Paid first = paid("20");
    Paid second = paid("20");
    jdbc.sql("update autra_banking_balance set balance = 25 where test_run_id = ?")
        .param(RUN.value())
        .update();
    List<ResponseEntity<String>> answers =
        inParallel(2, i -> reverse(byBusinessKey(i == 0 ? first : second, "20", "REFUND")));
    assertThat(answers.stream().filter(answer -> answer.getStatusCode().value() == 200)).hasSize(1);
    assertThat(answers)
        .filteredOn(answer -> answer.getStatusCode().value() == 422)
        .singleElement()
        .satisfies(
            answer ->
                assertThat(answer.getBody())
                    .isEqualTo(
                        "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The account"
                            + " balance does not cover the reversal amount.\"}]}"));
    assertBalance("5");
  }

  @Test
  void parallel_identical_keyed_requests_create_one_reversal_and_all_answer_it() throws Exception {
    Paid paid = paid("20");
    String body = byBusinessKey(paid, "5", "REFUND").replace("}", ",\"idempotencyKey\":\"same\"}");
    List<ResponseEntity<String>> answers = inParallel(6, i -> reverse(body));
    Set<String> ids = new HashSet<>();
    List<String> statuses = new ArrayList<>();
    for (ResponseEntity<String> answer : answers) {
      assertThat(answer.getStatusCode().value()).as(answer.getBody()).isEqualTo(200);
      ids.add(object(answer).text("id").orElseThrow());
      statuses.add(object(answer).text("status").orElseThrow());
    }
    assertThat(ids).containsExactly(idUnder("same"));
    assertThat(statuses)
        .as("the request that executed answers ACCEPTED and each that waited reads it now")
        .containsOnly("ACCEPTED", "COMPLETED")
        .containsOnlyOnce("ACCEPTED");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance("15");
  }

  @Test
  void the_list_filters_by_status_reason_and_creation_window_in_creation_order() {
    Paid paid = paid("20");
    String early = object(reverse(byBusinessKey(paid, "1", "REFUND"))).text("id").orElseThrow();
    pinned(NOW.plusSeconds(60));
    String late =
        object(reverse(byBusinessKey(paid, "2", "WITHDRAW_ERROR"))).text("id").orElseThrow();
    assertThat(ids(list("?accountUuid=" + BANK))).containsExactly(early, late);
    assertThat(ids(list("?accountUuid=" + BANK + "&reason=WITHDRAW_ERROR"))).containsExactly(late);
    assertThat(ids(list("?accountUuid=" + BANK + "&status=COMPLETED")))
        .containsExactly(early, late);
    assertThat(ids(list("?accountUuid=" + BANK + "&status=ACCEPTED"))).isEmpty();
    assertThat(ids(list("?accountUuid=" + BANK + "&from=2026-12-04T10:01:00Z")))
        .containsExactly(late);
    assertThat(ids(list("?accountUuid=" + BANK + "&to=2026-12-04T10:01:00Z")))
        .containsExactly(early);
    for (String invalid :
        List.of(
            "",
            "?accountUuid=",
            "?accountUuid=" + BANK + "&status=DONE",
            "?accountUuid=" + BANK + "&reason=OTHER",
            "?accountUuid=" + BANK + "&from=2026-12-04",
            "?accountUuid=" + BANK + "&to=")) {
      ResponseEntity<String> refused = list(invalid);
      assertThat(refused.getStatusCode().value()).as(invalid).isEqualTo(400);
      assertThat(refused.getBody()).as(invalid).contains("BAD_REQUEST");
    }
    assertThat(list("?accountUuid=" + OTHER_BANK).getBody()).contains("ACCOUNT_NOT_FOUND");
  }

  @Test
  void reversals_are_objects_of_the_run_that_reset_removes_and_identity_change_respects() {
    Paid paid = paid("20");
    String id = object(reverse(byBusinessKey(paid, "5", "REFUND"))).text("id").orElseThrow();
    String address = reversalAddress(id);
    var page = (ProviderObjectPage.Listed) provider.objects(new ProviderObjectQuery(RUN, null, 1));
    assertThat(page.objects())
        .extracting(state -> state.providerObjectId())
        .containsExactly(address);
    var next =
        (ProviderObjectPage.Listed)
            provider.objects(new ProviderObjectQuery(RUN, page.cursorToCarryOnFrom(1), 5));
    assertThat(next.objects())
        .extracting(state -> state.providerObjectId())
        .containsExactly(paid.address());
    assertThat(provider.theObjectsItHoldsUnder(RUN, List.of(address, paid.address())))
        .extracting(state -> state.identity().canonical())
        .containsExactlyInAnyOrder(address, paid.address());
    assertThat(provider.state(OTHER, address)).isEmpty();
    assertThatThrownBy(
            () ->
                provider.parse(
                    new ProviderConfiguration(
                        RUN,
                        List.of(
                            new ConfiguredAccount(
                                "owner",
                                Map.of(
                                    "clientId",
                                    "reversal-owner",
                                    "clientSecret",
                                    "synthetic-reversal-secret",
                                    "bankingAccountUuid",
                                    OTHER_BANK,
                                    "tenantId",
                                    OTHER_BANK,
                                    "documentId",
                                    AutraBankingOwners.documentOf(OTHER_BANK),
                                    "ownerId",
                                    "owner-0001"))),
                        List.of(),
                        List.of(),
                        Map.of())))
        .hasMessageContaining("Reset the test run first");
    reset(RUN);
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    assertThat(provider.state(RUN, address)).isEmpty();
  }

  @Test
  void runs_and_accounts_keep_their_receipts_and_reversals_apart() {
    Paid paid = paid("20");
    String otherBearer = token(RUN, "other");
    ResponseEntity<String> foreign =
        request(
            HttpMethod.POST,
            REVERSALS,
            RUN,
            otherBearer,
            byBusinessKey(paid, "1", "REFUND").replace(BANK, OTHER_BANK));
    assertThat(foreign.getStatusCode().value()).isEqualTo(404);
    assertThat(foreign.getBody()).contains("ORIGINAL_NOT_FOUND");
    assertThat(
            request(
                    HttpMethod.POST,
                    REVERSALS,
                    RUN,
                    otherBearer,
                    byBusinessKey(paid, "1", "REFUND"))
                .getBody())
        .contains("ACCOUNT_NOT_FOUND");
    configure(OTHER);
    String elsewhere = token(OTHER, "owner");
    ResponseEntity<String> otherRun =
        request(HttpMethod.POST, REVERSALS, OTHER, elsewhere, byBusinessKey(paid, "1", "REFUND"));
    assertThat(otherRun.getStatusCode().value()).isEqualTo(404);
    assertThat(otherRun.getBody()).contains("ORIGINAL_NOT_FOUND");
    String id = object(reverse(byBusinessKey(paid, "1", "REFUND"))).text("id").orElseThrow();
    assertThat(
            request(HttpMethod.GET, REVERSALS + "/" + id, OTHER, elsewhere, "")
                .getStatusCode()
                .value())
        .isEqualTo(404);
    assertThat(count(OTHER, "autra_banking_pix_reversal")).isZero();
  }

  @Test
  void a_keyless_reversal_starts_the_keyed_chain_of_its_generated_business_key() {
    Paid paid = paid("20");
    String body = byBusinessKey(paid, "2", "REFUND");
    ResponseEntity<String> first = reverse(body);
    String generated = object(first).text("businessKey").orElseThrow();
    String id = object(first).text("id").orElseThrow();
    ResponseEntity<String> repeated = reverseWithHeader(body, generated);
    assertThat(repeated.getStatusCode().value()).isEqualTo(200);
    assertThat(repeated.getBody())
        .isEqualTo(
            "{\"id\":\""
                + id
                + "\",\"accountUuid\":\""
                + BANK
                + "\",\"originalBusinessKey\":\""
                + paid.txId()
                + "\",\"businessKey\":\""
                + generated
                + "\",\"amount\":2,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\",\"completedAt\":\"2026-12-04T10:00:00Z\"}");
    assertThat(repeated.getBody()).isEqualTo(get(REVERSALS + "/" + id).getBody());
    ResponseEntity<String> otherBody =
        reverse(
            body.replace("\"amount\":2", "\"amount\":3")
                .replace("}", ",\"idempotencyKey\":\"" + generated + "\"}"));
    assertThat(otherBody.getStatusCode().value()).isEqualTo(200);
    assertThat(otherBody.getBody()).isEqualTo(repeated.getBody());
    assertThat(count(RUN, "autra_banking_pix_reversal")).isEqualTo(1);
    assertBalance("18");
    assertThat(
            jdbc.sql(
                    "select verdict from autra_keyed_exchange where test_run_id = ? and key_value = ? order by arrival, seq")
                .params(RUN.value(), generated)
                .query(String.class)
                .list())
        .containsExactly(
            "FIRST_REQUEST", "OBJECT_ANSWERED_AS_IT_STANDS", "OBJECT_ANSWERED_AS_IT_STANDS");
  }

  @Test
  void
      the_keyed_history_reads_a_reversal_repeat_as_answered_as_it_stands_and_a_charge_as_replayed() {
    String chargeKey = nextKey();
    assertThat(post(charge("20.00", chargeKey)).getStatusCode().value()).isEqualTo(200);
    assertThat(post(charge("20.00", chargeKey)).getStatusCode().value()).isEqualTo(200);
    Paid paid = paid("20.00");
    String body =
        byBusinessKey(paid, "2", "REFUND").replace("}", ",\"idempotencyKey\":\"inspected-1\"}");
    assertThat(reverse(body).getStatusCode().value()).isEqualTo(200);
    assertThat(reverse(body).getStatusCode().value()).isEqualTo(200);

    JsonNode inspected =
        json.readTree(
            http.get()
                .uri("/__simulator/autra/idempotency?testRunId=" + RUN.value())
                .retrieve()
                .body(String.class));

    assertThat(exchangeUnder(inspected, "inspected-1").path("role").asString())
        .isEqualTo("current-state idempotency key");
    assertThat(verdictsOf(exchangeUnder(inspected, "inspected-1")))
        .containsExactly("FIRST_REQUEST", "OBJECT_ANSWERED_AS_IT_STANDS");
    assertThat(exchangeUnder(inspected, chargeKey).path("role").asString())
        .isEqualTo("true idempotency key");
    assertThat(verdictsOf(exchangeUnder(inspected, chargeKey)))
        .containsExactly("FIRST_REQUEST", "TRUE_IDEMPOTENT_REPLAY");
    List<String> declared = new ArrayList<>();
    for (JsonNode key : inspected.path("keys")) {
      if (Set.of("idempotencyKey", "Idempotency-Key").contains(key.path("name").asString())) {
        declared.add(
            key.path("name").asString()
                + " "
                + key.path("role").asString()
                + " "
                + key.path("operations").get(0).asString());
      }
    }
    assertThat(declared)
        .containsExactly(
            "idempotencyKey true idempotency key POST /v1/banking/pix/charges/immediate",
            "idempotencyKey current-state idempotency key POST /v1/banking/pix/reversals",
            "Idempotency-Key current-state idempotency key POST /v1/banking/pix/reversals");
    String html =
        http.get()
            .uri("/ui/idempotency?provider=autra&testRunId=" + RUN.value())
            .retrieve()
            .body(String.class);
    assertThat(html)
        .contains(
            "current-state idempotency key",
            "OBJECT_ANSWERED_AS_IT_STANDS",
            "TRUE_IDEMPOTENT_REPLAY",
            "inspected-1",
            chargeKey,
            "POST /v1/banking/pix/reversals");
  }

  private static JsonNode exchangeUnder(JsonNode inspected, String keyValue) {
    for (JsonNode exchange : inspected.path("exchanges")) {
      if (exchange.path("keyValue").asString().equals(keyValue)) {
        return exchange;
      }
    }
    throw new AssertionError("no exchange under " + keyValue + " in " + inspected);
  }

  private static List<String> verdictsOf(JsonNode exchange) {
    List<String> verdicts = new ArrayList<>();
    for (JsonNode request : exchange.path("requests")) {
      verdicts.add(request.path("verdict").asString());
    }
    return verdicts;
  }

  @Test
  void a_nul_character_in_stored_text_is_refused_before_postgresql_sees_it() {
    Paid paid = paid("20");
    String nul = "a\\u0000b";
    String valid = byBusinessKey(paid, "1", "REFUND");
    for (String invalid :
        List.of(
            valid.replace("}", ",\"description\":\"" + nul + "\"}"),
            valid.replace(paid.txId(), nul),
            valid.replace("}", ",\"originalEndToEnd\":\"" + nul + "\"}"),
            valid.replace("}", ",\"originalReceivedId\":\"" + nul + "\"}"))) {
      ResponseEntity<String> refused = reverse(invalid);
      assertThat(refused.getStatusCode().value()).as(invalid).isEqualTo(400);
      assertThat(refused.getBody()).as(invalid).contains("BAD_REQUEST");
    }
    ResponseEntity<String> key =
        reverse(valid.replace("}", ",\"idempotencyKey\":\"" + nul + "\"}"));
    assertThat(key.getStatusCode().value()).isEqualTo(400);
    assertThat(key.getBody()).contains("INVALID_IDEMPOTENCY_KEY");
    ResponseEntity<String> account = reverse(valid.replace(BANK, nul));
    assertThat(account.getStatusCode().value()).isEqualTo(404);
    assertThat(account.getBody()).contains("ACCOUNT_NOT_FOUND");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    assertBalance("20");
  }

  @Test
  void
      the_container_refuses_a_nul_in_the_reversal_path_and_the_key_header_before_the_app_reads_them() {
    Paid paid = paid("20");
    ResponseEntity<String> read = exchanged(REVERSALS + "/a%00b");
    assertThat(read.getStatusCode().value()).isEqualTo(400);
    assertThat(read.getBody()).doesNotContain("\"errors\"");
    String keyed = rawlyReversedWithKey(byBusinessKey(paid, "1", "REFUND"), "a" + (char) 0 + "b");
    assertThat(keyed).startsWith("HTTP/1.1 400").doesNotContain("\"errors\"");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    assertBalance("20");
  }

  @Test
  void a_nul_character_in_a_reversal_read_is_refused_before_postgresql_sees_it() {
    Paid paid = paid("20");
    String id = object(reverse(byBusinessKey(paid, "1", "REFUND"))).text("id").orElseThrow();
    ResponseEntity<String> foreign = exchanged(REVERSALS + "/" + id + "?accountUuid=a%00b");
    assertThat(foreign.getStatusCode().value()).isEqualTo(404);
    assertThat(foreign.getBody()).contains("REVERSAL_NOT_FOUND");
    ResponseEntity<String> unowned = exchanged(REVERSALS + "?accountUuid=a%00b");
    assertThat(unowned.getStatusCode().value()).isEqualTo(404);
    assertThat(unowned.getBody()).contains("ACCOUNT_NOT_FOUND");
    for (String filter : List.of("status", "reason", "from", "to")) {
      ResponseEntity<String> refused =
          exchanged(REVERSALS + "?accountUuid=" + BANK + "&" + filter + "=a%00b");
      assertThat(refused.getStatusCode().value()).as(filter).isEqualTo(400);
      assertThat(refused.getBody()).as(filter).contains("BAD_REQUEST");
    }
    assertThat(ids(exchanged(REVERSALS + "?accountUuid=" + BANK))).containsExactly(id);
  }

  @Test
  void invalid_requests_create_nothing_and_debit_nothing() {
    Paid paid = paid("20");
    for (String invalid :
        List.of(
            "[]",
            "{}",
            byBusinessKey(paid, "0", "REFUND"),
            byBusinessKey(paid, "1.001", "REFUND"),
            byBusinessKey(paid, "\"1\"", "REFUND"),
            byBusinessKey(paid, "1", "OTHER"),
            byBusinessKey(paid, "1", "REFUND").replace("}", ",\"extra\":1}"),
            byBusinessKey(paid, "1", "REFUND").replace("}", ",\"description\":1}"))) {
      assertThat(reverse(invalid).getStatusCode().value()).as(invalid).isEqualTo(400);
    }
    assertThat(reverse(byBusinessKey(paid, "1", "OTHER")).getBody()).contains("INVALID_REASON");
    assertThat(count(RUN, "autra_banking_pix_reversal")).isZero();
    assertBalance("20");
  }

  @Test
  void the_balance_table_refuses_a_debit_below_zero() {
    paid("20");
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_banking_balance set balance = balance - 21 where test_run_id = ?")
                    .param(RUN.value())
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void pinned(Instant now) {
    clock.pin(RUN, now);
    bearer = token(RUN, "owner");
  }

  private interface Attempt {
    ResponseEntity<String> made(int index);
  }

  private List<ResponseEntity<String>> inParallel(int times, Attempt attempt) throws Exception {
    List<ResponseEntity<String>> answers = new ArrayList<>();
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<ResponseEntity<String>>> pending = new ArrayList<>();
      for (int i = 0; i < times; i++) {
        int index = i;
        Callable<ResponseEntity<String>> call = () -> attempt.made(index);
        pending.add(workers.submit(call));
      }
      for (var result : pending) {
        answers.add(result.get(30, TimeUnit.SECONDS));
      }
    }
    return answers;
  }

  private record Paid(String id, String txId, String address, String endToEnd) {}

  private Paid paid(String amount) {
    var created = object(post(charge(amount, nextKey())));
    String id = created.text("id").orElseThrow();
    String address = chargeAddress(id);
    assertThat(
            provider.complete(
                new HostedCompletionRequest(
                    RUN, address, PayerOutcome.PAID, null, ObjectOrigin.CONTROL_API)))
        .isInstanceOf(HostedCompletionOutcome.Completed.class);
    return new Paid(
        id,
        created.text("txId").orElseThrow(),
        address,
        provider.state(RUN, address).orElseThrow().relatedObjects().get("endToEnd"));
  }

  private String nextKey() {
    charges++;
    return "ABCDEFGHIJKLMNOPQRSTUVWXY" + (char) ('A' + charges);
  }

  private static String byBusinessKey(Paid paid, String amount, String reason) {
    return "{\"accountUuid\":\""
        + BANK
        + "\",\"originalBusinessKey\":\""
        + paid.txId()
        + "\",\"amount\":"
        + amount
        + ",\"reason\":\""
        + reason
        + "\"}";
  }

  private String charge(String amount, String key) {
    return "{\"accountUuid\":\""
        + BANK
        + "\",\"pixKey\":\""
        + pixKey
        + "\",\"amount\":"
        + amount
        + ",\"idempotencyKey\":\""
        + key
        + "\"}";
  }

  private List<String> ids(ResponseEntity<String> listed) {
    assertThat(listed.getStatusCode().value()).isEqualTo(200);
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

  private void assertBalance(String expected) {
    var response =
        AutraJsonReader.objectIn(
                http.get()
                    .uri("/__simulator/autra/accounts/owner/balance?testRunId=" + RUN.value())
                    .retrieve()
                    .body(String.class))
            .orElseThrow();
    assertThat(new BigDecimal(response.number("balance").orElseThrow()))
        .isEqualByComparingTo(expected);
  }

  private String idUnder(String businessKey) {
    return jdbc.sql(
            "select id from autra_banking_pix_reversal where test_run_id = ? and business_key = ?")
        .params(RUN.value(), businessKey)
        .query(String.class)
        .single();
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

  private ResponseEntity<String> post(String body) {
    return request(HttpMethod.POST, CHARGES, RUN, bearer, body);
  }

  private ResponseEntity<String> reverse(String body) {
    return request(HttpMethod.POST, REVERSALS, RUN, bearer, body);
  }

  private ResponseEntity<String> reverseWithHeader(String body, String key) {
    return http.post()
        .uri(REVERSALS)
        .header(TestRunHeader.NAME, RUN.value())
        .header("Idempotency-Key", key)
        .headers(headers -> headers.setBearerAuth(bearer))
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> exchanged(String path) {
    return http.get()
        .uri(URI.create("http://localhost:" + port + path))
        .header(TestRunHeader.NAME, RUN.value())
        .headers(headers -> headers.setBearerAuth(bearer))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private String rawlyReversedWithKey(String body, String key) {
    byte[] payload = body.getBytes(StandardCharsets.UTF_8);
    String head =
        "POST "
            + REVERSALS
            + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
            + TestRunHeader.NAME
            + ": "
            + RUN.value()
            + "\r\nAuthorization: Bearer "
            + bearer
            + "\r\nIdempotency-Key: "
            + key
            + "\r\nContent-Type: application/json\r\nContent-Length: "
            + payload.length
            + "\r\n\r\n";
    try (Socket socket = new Socket("localhost", port)) {
      socket.setSoTimeout(30_000);
      socket.getOutputStream().write(head.getBytes(StandardCharsets.UTF_8));
      socket.getOutputStream().write(payload);
      socket.getOutputStream().flush();
      return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException unreachable) {
      throw new UncheckedIOException(unreachable);
    }
  }

  private ResponseEntity<String> get(String path) {
    return request(HttpMethod.GET, path, RUN, bearer, "");
  }

  private ResponseEntity<String> list(String query) {
    return get(REVERSALS + query);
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
    assertThat(response.getStatusCode().value())
        .as(String.valueOf(response.getBody()))
        .isEqualTo(200);
    return AutraJsonReader.objectIn(String.valueOf(response.getBody())).orElseThrow();
  }

  private String pixKey(TestRunId run, String token, String account) {
    return object(
            request(
                HttpMethod.POST,
                "/v1/banking/accounts/" + account + "/pix-keys",
                run,
                token,
                "{\"type\":\"EVP\"}"))
        .text("value")
        .orElseThrow();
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
                            "reversal-owner",
                            "clientSecret",
                            "synthetic-reversal-secret",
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
                            "reversal-other",
                            "clientSecret",
                            "synthetic-reversal-secret",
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
                    "Authorization",
                    AutraWire.basic("reversal-" + owner, "synthetic-reversal-secret"))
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
