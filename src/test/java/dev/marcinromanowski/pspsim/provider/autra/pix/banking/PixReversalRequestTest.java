package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PixReversalRequestTest {
  private static final char NUL = 0;
  private static final String VALID =
      "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":20.00,\"reason\":\"REFUND\"}";

  @Test
  void a_valid_request_names_its_account_amount_reason_and_references() {
    PixReversalRequest request =
        parse(
            VALID.replace(
                "}",
                ",\"originalBusinessKey\":\"TX\",\"originalReceivedId\":\"R\",\"description\":\"d\"}"));
    assertThat(request.accountUuid()).isEqualTo("bank");
    assertThat(request.amount().value().toString()).isEqualTo("20.00");
    assertThat(request.reason()).isEqualTo(PixReversalReason.REFUND);
    assertThat(request.reference(PixReversalRequest.BUSINESS_KEY)).contains("TX");
    assertThat(request.reference(PixReversalRequest.RECEIVED_ID)).contains("R");
    assertThat(request.reference(PixReversalRequest.END_TO_END)).contains("E2E");
    assertThat(request.description()).isEqualTo("d");
    assertThat(request.idempotencyKey()).isNull();
    assertThat(parse(VALID).reference(PixReversalRequest.BUSINESS_KEY)).isEmpty();
    assertThat(parse(VALID).description()).isNull();
  }

  @Test
  void the_keyed_history_fingerprint_reads_validated_data_and_ignores_where_the_key_came_from() {
    var plain = parse(VALID.replace("}", ",\"idempotencyKey\":\"k\"}")).fingerprinted();
    var spelled = call(VALID.replace("20.00", "2E+1"), Map.of("Idempotency-Key", List.of("k")));
    assertThat(PixReversalRequest.parsed(spelled).fingerprinted()).isEqualTo(plain);
    assertThat(plain.method()).isEqualTo("POST");
    assertThat(plain.path()).isEqualTo(AutraPixBanking.REVERSALS_PATH);
    assertThat(plain.comparedParameters())
        .containsExactly("accountUuid=bank", "amount=20", "originalEndToEnd=E2E", "reason=REFUND");
    assertThat(
            parse(VALID.replace("}", ",\"description\":\"\",\"originalReceivedId\":\"R\"}"))
                .fingerprinted()
                .comparedParameters())
        .containsExactly(
            "accountUuid=bank",
            "amount=20",
            "description=",
            "originalEndToEnd=E2E",
            "originalReceivedId=R",
            "reason=REFUND");
  }

  @Test
  void the_key_comes_from_the_header_or_the_body_and_both_must_agree() {
    assertThat(
            PixReversalRequest.parsed(call(VALID, Map.of("idempotency-key", List.of("h"))))
                .idempotencyKey())
        .isEqualTo("h");
    assertThat(parse(VALID.replace("}", ",\"idempotencyKey\":\"b\"}")).idempotencyKey())
        .isEqualTo("b");
    String both = VALID.replace("}", ",\"idempotencyKey\":\"same\"}");
    assertThat(
            PixReversalRequest.parsed(call(both, Map.of("Idempotency-Key", List.of("same"))))
                .idempotencyKey())
        .isEqualTo("same");
    String longest = "é".repeat(PixReversalRequest.LONGEST_KEY);
    assertThat(
            PixReversalRequest.parsed(call(VALID, Map.of("Idempotency-Key", List.of(longest))))
                .idempotencyKey())
        .isEqualTo(longest);
    assertThat(
            PixReversalRequest.parsed(call(VALID, Map.of("X-Other", List.of("x"))))
                .idempotencyKey())
        .isNull();
    for (AutraApiCall refused :
        List.of(
            call(both, Map.of("Idempotency-Key", List.of("other"))),
            call(VALID, Map.of("Idempotency-Key", List.of("a", "b"))),
            call(VALID, Map.of("Idempotency-Key", List.of(" "))),
            call(VALID, Map.of("Idempotency-Key", List.of("k".repeat(256)))),
            call(VALID.replace("}", ",\"idempotencyKey\":\"\"}"), Map.of()),
            call(VALID.replace("}", ",\"idempotencyKey\":1}"), Map.of()),
            call(VALID.replace("}", ",\"idempotencyKey\":null}"), Map.of()),
            call(VALID.replace("}", ",\"idempotencyKey\":\"a\\u0000b\"}"), Map.of()),
            call(VALID, Map.of("Idempotency-Key", List.of("a" + NUL + "b"))))) {
      assertThatThrownBy(() -> PixReversalRequest.parsed(refused))
          .isInstanceOfSatisfying(
              BankingInputRejected.class,
              error -> assertThat(error.code()).isEqualTo("INVALID_IDEMPOTENCY_KEY"));
    }
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "[]|BAD_REQUEST",
        "{}|BAD_REQUEST",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"REFUND\",\"extra\":1}|BAD_REQUEST",
        "{\"accountUuid\":\" \",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"REFUND\"}|BAD_REQUEST",
        "{\"accountUuid\":1,\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"REFUND\"}|BAD_REQUEST",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":0,\"reason\":\"REFUND\"}|INVALID_AMOUNT",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":\"1\",\"reason\":\"REFUND\"}|INVALID_AMOUNT",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1.001,\"reason\":\"REFUND\"}|INVALID_AMOUNT",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1}|INVALID_REASON",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"refund\"}|INVALID_REASON",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":1}|INVALID_REASON",
        "{\"accountUuid\":\"bank\",\"amount\":1,\"reason\":\"REFUND\"}|ORIGINAL_REQUIRED",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\" \",\"amount\":1,\"reason\":\"REFUND\"}|BAD_REQUEST",
        "{\"accountUuid\":\"bank\",\"originalBusinessKey\":1,\"amount\":1,\"reason\":\"REFUND\"}|BAD_REQUEST",
        "{\"accountUuid\":\"bank\",\"originalReceivedId\":null,\"amount\":1,\"reason\":\"REFUND\"}|BAD_REQUEST",
        "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"REFUND\",\"description\":1}|BAD_REQUEST"
      })
  void each_invalid_field_is_refused_with_its_own_code(String body, String code) {
    assertThatThrownBy(() -> parse(body))
        .isInstanceOfSatisfying(
            BankingInputRejected.class, error -> assertThat(error.code()).isEqualTo(code));
  }

  @Test
  void a_nul_character_postgresql_cannot_store_is_refused_in_text_fields() {
    for (String field :
        List.of("description", "originalBusinessKey", "originalReceivedId", "originalEndToEnd")) {
      for (String value : List.of("a\\u0000b", "\\u0000b")) {
        String body = VALID.replace("}", ",\"" + field + "\":\"" + value + "\"}");
        assertThatThrownBy(() -> parse(body))
            .as(field + " " + value)
            .isInstanceOfSatisfying(
                BankingInputRejected.class,
                error -> {
                  assertThat(error.code()).isEqualTo("BAD_REQUEST");
                  assertThat(error.detail()).startsWith(field).contains("without NUL characters");
                });
      }
    }
    assertThat(parse(VALID.replace("}", ",\"description\":\"a\\u0001b\"}")).description())
        .isEqualTo("a\u0001b");
  }

  @Test
  void a_received_id_alone_is_a_reference_and_reaches_the_lookup() {
    assertThat(
            parse(
                    "{\"accountUuid\":\"bank\",\"originalReceivedId\":\"R\",\"amount\":1,\"reason\":\"REFUND\"}")
                .reference(PixReversalRequest.RECEIVED_ID))
        .contains("R");
  }

  private static PixReversalRequest parse(String body) {
    return PixReversalRequest.parsed(call(body, Map.of()));
  }

  private static AutraApiCall call(String body, Map<String, List<String>> headers) {
    return AutraApiCall.of("POST", AutraPixBanking.REVERSALS_PATH, headers, Map.of(), body);
  }
}
