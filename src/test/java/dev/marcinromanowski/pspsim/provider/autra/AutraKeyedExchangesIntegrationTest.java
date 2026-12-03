package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.idempotency.ExchangeVerdict;
import dev.marcinromanowski.pspsim.kernel.idempotency.FingerprintedRequest;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchange;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangePage;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangeQuery;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedOutcome;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedRequest;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedAnswer;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedObservation;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AutraKeyedExchangesIntegrationTest extends PostgresBackedTest {

  private static final TestRunId RUN = TestRunId.of("autra-keyed-exchanges-it");
  private static final TestRunId ELSEWHERE = TestRunId.of("autra-keyed-exchanges-elsewhere-it");
  private static final Instant NOW = Instant.parse("2026-09-22T10:00:00Z");
  private static final String ACCOUNT = "merchant-1";
  private static final String ORDER = "one-order";

  @Autowired private AutraKeyedExchanges exchanges;
  @Autowired private AutraPayments payments;

  @BeforeEach
  @AfterEach
  void forgetTheRuns() {
    exchanges.clear(RUN);
    exchanges.clear(ELSEWHERE);
    payments.clear(RUN);
    payments.clear(ELSEWHERE);
  }

  @Test
  void an_answer_without_a_card_is_readable_after_clearing_cards_and_keeps_its_secret_withheld() {
    exchanges.observed(observed(RUN, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));

    assertThat(payments.clear(RUN)).isZero();
    assertThat(pageOf(RUN).exchanges())
        .singleElement()
        .satisfies(
            exchange -> {
              assertThat(exchange.provider()).isEqualTo(AutraIdentity.AUTRA);
              assertThat(exchange.testRunId()).isEqualTo(RUN);
              assertThat(exchange.accountId()).isEqualTo(ACCOUNT);
              assertThat(exchange.keyName()).isEqualTo(AutraKeyMechanisms.ORDER_ID);
              assertThat(exchange.keyValue()).isEqualTo(ORDER);
              assertThat(exchange.requests())
                  .singleElement()
                  .satisfies(
                      request -> {
                        assertThat(request.sequence()).isZero();
                        assertThat(request.verdict()).isEqualTo(ExchangeVerdict.FIRST_REQUEST);
                        assertThat(request.operation())
                            .isEqualTo(AutraOperations.PRE_AUTHORIZATION);
                        assertThat(request.httpStatus()).isEqualTo(200);
                        assertThat(request.contentType()).isEqualTo("application/json");
                        assertThat(request.body())
                            .contains("ACCEPTED", "transactionalToken")
                            .doesNotContain("the-session-token");
                        assertThat(request.providerObjectId()).isNull();
                        assertThat(request.stateChanged()).isFalse();
                        assertThat(request.transportFault()).isNull();
                        assertThat(request.at()).isEqualTo(NOW);
                        assertThat(request.answerKept()).isTrue();
                        assertThat(request.fingerprint()).isNotBlank();
                      });
            });
  }

  @Test
  void pages_group_the_whole_history_per_account_and_key_and_keep_first_arrival_order() {
    exchanges.observed(observed(RUN, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));
    exchanges.observed(observed(RUN, "merchant-2", AutraKeyMechanisms.ORDER_ID, ORDER));
    exchanges.observed(observed(RUN, ACCOUNT, AutraKeyMechanisms.PAYMENT_ID, ORDER));
    exchanges.observed(observed(ELSEWHERE, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));
    exchanges.observed(observed(RUN, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));

    KeyedExchangePage first =
        exchanges.exchanges(new KeyedExchangeQuery(RUN, KeyedExchangeQuery.FROM_THE_NEWEST, 2));
    assertThat(first.exchanges())
        .extracting(KeyedExchange::accountId, KeyedExchange::keyName)
        .containsExactly(
            tuple(ACCOUNT, AutraKeyMechanisms.PAYMENT_ID),
            tuple("merchant-2", AutraKeyMechanisms.ORDER_ID));
    long cursor = first.exchanges().getLast().arrival();
    assertThat(first.cursorToCarryOnFrom(2)).isEqualTo(String.valueOf(cursor));
    KeyedExchangePage next = exchanges.exchanges(new KeyedExchangeQuery(RUN, cursor, 2));
    assertThat(next.exchanges())
        .singleElement()
        .satisfies(
            exchange -> {
              assertThat(exchange.accountId()).isEqualTo(ACCOUNT);
              assertThat(exchange.keyName()).isEqualTo(AutraKeyMechanisms.ORDER_ID);
              assertThat(exchange.requests())
                  .extracting(KeyedRequest::sequence)
                  .containsExactly(0, 1);
              assertThat(exchange.requests())
                  .extracting(KeyedRequest::verdict)
                  .containsExactly(ExchangeVerdict.FIRST_REQUEST, ExchangeVerdict.REPEAT_ADMITTED);
              assertThat(exchange.requests())
                  .extracting(KeyedRequest::fingerprint)
                  .containsOnly(exchange.requests().getFirst().fingerprint());
            });
    assertThat(next.cursorToCarryOnFrom(2)).isNull();
    assertThat(pageOf(ELSEWHERE).exchanges()).hasSize(1);
  }

  @Test
  void clearing_one_run_leaves_the_other_runs_history_and_clearing_all_removes_both() {
    exchanges.observed(observed(RUN, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));
    exchanges.observed(observed(ELSEWHERE, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));

    exchanges.clear(RUN);

    assertThat(pageOf(RUN).exchanges()).isEmpty();
    assertThat(pageOf(ELSEWHERE).exchanges()).hasSize(1);
    exchanges.observed(observed(RUN, ACCOUNT, AutraKeyMechanisms.ORDER_ID, ORDER));

    exchanges.clearAll();

    assertThat(pageOf(RUN).exchanges()).isEmpty();
    assertThat(pageOf(ELSEWHERE).exchanges()).isEmpty();
  }

  private KeyedExchangePage pageOf(TestRunId run) {
    return exchanges.exchanges(new KeyedExchangeQuery(run, KeyedExchangeQuery.FROM_THE_NEWEST, 10));
  }

  private static KeyedObservation observed(
      TestRunId run, String account, String key, String value) {
    return new KeyedObservation(
        run,
        account,
        key,
        value,
        AutraOperations.PRE_AUTHORIZATION,
        KeyedOutcome.RAN_THE_OPERATION,
        new FingerprintedRequest(
            "POST", "/v1/acquiring/payments/pre-authorization", Map.of("amount", List.of("10.00"))),
        new KeyedAnswer(
            200,
            Map.of(
                "status", List.of("ACCEPTED"), "transactionalToken", List.of("the-session-token"))),
        null,
        false,
        null,
        NOW);
  }
}
