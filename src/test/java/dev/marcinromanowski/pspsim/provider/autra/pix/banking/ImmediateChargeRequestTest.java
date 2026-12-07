package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.time.Instant;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ImmediateChargeRequestTest {
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final String VALID =
      "{\"accountUuid\":\"a\",\"pixKey\":\"key\",\"amount\":20.00,\"idempotencyKey\":\"ABCDEFGHIJKLMNOPQRSTUVWXYZ\"}";

  @Test
  void default_expiration_and_decimal_spelling_have_one_semantic_fingerprint() {
    ImmediateChargeRequest implicit = parse(VALID);
    ImmediateChargeRequest explicit =
        parse(VALID.replace("20.00", "20").replace("}", ",\"expirationSeconds\":86400}"));
    assertThat(implicit.fingerprinted()).isEqualTo(explicit.fingerprinted());
    assertThat(implicit.expirationSeconds()).isEqualTo(86400);
    assertThat(implicit.amount()).isEqualByComparingTo("20");
    assertThat(parse(VALID.replace("20.00", "1e100000")).amount().toString())
        .isEqualTo("1E+100000");
  }

  @ParameterizedTest
  @CsvSource({"20.00,20.00", "100,100", "20.5,20.5", "0.10,0.10"})
  void the_amount_keeps_the_form_the_client_sent_it_in(String sent, String kept) {
    assertThat(parse(VALID.replace("20.00", sent)).amount().toString()).isEqualTo(kept);
  }

  @ParameterizedTest
  @CsvSource({
    "amount,0,INVALID_AMOUNT",
    "amount,-1,INVALID_AMOUNT",
    "amount,\"20\",INVALID_AMOUNT",
    "amount,null,INVALID_AMOUNT",
    "amount,1e2147483649,INVALID_AMOUNT",
    "amount,100e2147483647,INVALID_AMOUNT",
    "expirationSeconds,0,INVALID_EXPIRATION",
    "expirationSeconds,-1,INVALID_EXPIRATION",
    "expirationSeconds,0.5,INVALID_EXPIRATION",
    "expirationSeconds,\"1\",INVALID_EXPIRATION",
    "expirationSeconds,null,INVALID_EXPIRATION",
    "expirationSeconds,9223372036854775807,INVALID_EXPIRATION",
    "expirationSeconds,99999999999999,INVALID_EXPIRATION",
    "accountUuid,\"\",BAD_REQUEST",
    "accountUuid,\" \",BAD_REQUEST",
    "pixKey,\"\",INVALID_PIX_KEY",
    "pixKey,\" \",INVALID_PIX_KEY",
    "accountUuid,null,BAD_REQUEST",
    "pixKey,null,INVALID_PIX_KEY",
    "idempotencyKey,\"short\",INVALID_IDEMPOTENCY_KEY",
    "idempotencyKey,\"ABCDEFGHIJKLMNOPQRSTUVWXYZ-\",INVALID_IDEMPOTENCY_KEY"
  })
  void wrong_types_and_values_are_refused_with_the_specific_field_code(
      String field, String value, String code) {
    var body = AutraJsonReader.objectIn(VALID).orElseThrow();
    var fields = new LinkedHashMap<>(body.members());
    fields.put(
        field, AutraJsonReader.objectIn("{\"value\":" + value + "}").orElseThrow().member("value"));
    assertThatThrownBy(() -> ImmediateChargeRequest.parsed(new AutraJson.JsonObject(fields), NOW))
        .isInstanceOfSatisfying(
            ChargeInputRejected.class, error -> assertThat(error.code()).isEqualTo(code));
  }

  @Test
  void extra_and_missing_required_fields_are_not_ignored() {
    assertThatThrownBy(() -> parse(VALID.replace("}", ",\"payerName\":\"Payer\"}")))
        .isInstanceOfSatisfying(
            ChargeInputRejected.class, error -> assertThat(error.code()).isEqualTo("BAD_REQUEST"));
    assertThatThrownBy(() -> parse("{}"))
        .isInstanceOfSatisfying(
            ChargeInputRejected.class, error -> assertThat(error.code()).isEqualTo("BAD_REQUEST"));
    assertThatThrownBy(() -> parse(VALID.replace("ABCDEFGHIJKLMNOPQRSTUVWXYZ", "A".repeat(36))))
        .isInstanceOfSatisfying(
            ChargeInputRejected.class,
            error -> assertThat(error.code()).isEqualTo("INVALID_IDEMPOTENCY_KEY"));
  }

  private static ImmediateChargeRequest parse(String value) {
    return ImmediateChargeRequest.parsed(AutraJsonReader.objectIn(value).orElseThrow(), NOW);
  }
}
