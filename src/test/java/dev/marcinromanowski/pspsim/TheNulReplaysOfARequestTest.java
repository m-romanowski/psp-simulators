package dev.marcinromanowski.pspsim;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TheNulReplaysOfARequestTest {

  private final TheNulReplaysOfARequest replays =
      new TheNulReplaysOfARequest(JsonMapper.builder().build());

  @Test
  void
      a_nul_replaces_the_middle_character_of_three_or_more_and_pads_a_shorter_value_never_at_an_end() {
    String aGrin = Character.toString(0x1F600);

    assertThat(TheNulReplaysOfARequest.withANulInside("")).isEqualTo("x\u0000x");
    assertThat(TheNulReplaysOfARequest.withANulInside("a")).isEqualTo("x\u0000a");
    assertThat(TheNulReplaysOfARequest.withANulInside("ab")).isEqualTo("a\u0000b");
    assertThat(TheNulReplaysOfARequest.withANulInside("EUR")).isEqualTo("E\u0000R");
    assertThat(TheNulReplaysOfARequest.withANulInside("abcd")).isEqualTo("ab\u0000d");
    assertThat(TheNulReplaysOfARequest.withANulInside(aGrin + aGrin + aGrin))
        .as("a NUL taking half of a surrogate pair would leave the other half unpaired")
        .isEqualTo(aGrin + "\u0000" + aGrin);
  }

  @Test
  void
      every_query_parameter_name_and_value_is_replayed_once_and_the_other_pairs_as_they_were_sent() {
    assertThat(replays.of(aRequest("GET", "/pay?a=1&&b=t%C3%B3w", null, null)))
        .extracting(ANulReplay::where, ANulReplay::path)
        .containsExactly(
            tuple("query parameter name a", "/pay?x%00a=1&&b=t%C3%B3w"),
            tuple("query parameter a", "/pay?a=x%001&&b=t%C3%B3w"),
            tuple("query parameter name b", "/pay?a=1&&x%00b=t%C3%B3w"),
            tuple("query parameter b", "/pay?a=1&&b=t%00w"));
  }

  @Test
  void the_value_a_nul_is_placed_in_is_encoded_again_as_a_form_encoder_writes_it() {
    assertThat(replays.of(aRequest("GET", "/pay?a=a%20bcd", null, null)))
        .extracting(ANulReplay::path)
        .containsExactly("/pay?x%00a=a%20bcd", "/pay?a=a+%00cd");
  }

  @Test
  void a_pair_without_an_equals_sign_is_replayed_with_a_nul_in_its_name_and_given_no_value() {
    assertThat(replays.of(aRequest("GET", "/pay?flag&a=1", null, null)))
        .extracting(ANulReplay::where, ANulReplay::path)
        .containsExactly(
            tuple("query parameter name flag", "/pay?fl%00g&a=1"),
            tuple("query parameter name a", "/pay?flag&x%00a=1"),
            tuple("query parameter a", "/pay?flag&a=x%001"));
  }

  @Test
  void an_empty_pair_carries_nothing_to_replay_and_stays_where_it_was_sent() {
    assertThat(replays.of(aRequest("GET", "/pay?&&a=1&", null, null)))
        .extracting(ANulReplay::path)
        .containsExactly("/pay?&&x%00a=1&", "/pay?&&a=x%001&");
  }

  @Test
  void a_basic_credential_is_replayed_with_a_nul_in_its_user_id_and_then_in_its_password() {
    ARecordedWireRequest sent =
        new ARecordedWireRequest(
            ProviderId.of("grow"),
            "POST",
            "/token",
            new LinkedHashMap<>(Map.of("Authorization", "Basic " + base64("id:secret"))),
            null);

    assertThat(replays.of(sent))
        .extracting(ANulReplay::where, replay -> replay.headers().get("Authorization"))
        .containsExactly(
            tuple("Basic user id", "Basic " + base64("i\u0000d:secret")),
            tuple("Basic password", "Basic " + base64("id:sec\u0000et")));
  }

  @Test
  void every_form_field_name_and_value_is_replayed_once_and_the_other_fields_as_they_were_sent() {
    String sent = "x=1&card%5Bno%5D=hello%20world";

    assertThat(
            replays.of(
                aRequest(
                    "POST", "/pay?q=1", "application/x-www-form-urlencoded; charset=UTF-8", sent)))
        .extracting(ANulReplay::where, ANulReplay::path, ANulReplay::body)
        .containsExactly(
            tuple("query parameter name q", "/pay?x%00q=1", sent),
            tuple("query parameter q", "/pay?q=x%001", sent),
            tuple("form field name x", "/pay?q=1", sent.replace("x=1", "x%00x=1")),
            tuple("form field x", "/pay?q=1", sent.replace("x=1", "x=x%001")),
            tuple("form field name card[no]", "/pay?q=1", sent.replace("%5Bno", "%00no")),
            tuple("form field card[no]", "/pay?q=1", sent.replace("%20", "%00")));
  }

  @Test
  void every_json_key_and_string_nested_or_in_an_array_is_replayed_once_and_nothing_else_moves() {
    String sent =
        "{ 'a': {'b': ['c', 'de']}, 'n': 10.50, 's': 'q\\'r', 't': true }".replace('\'', '"');

    assertThat(replays.of(aRequest("POST", "/pay", "application/json", sent)))
        .extracting(ANulReplay::where, ANulReplay::body)
        .containsExactly(
            tuple("JSON key at /a", sent.replace("\"a\"", "\"x\\u0000a\"")),
            tuple("JSON key at /a/b", sent.replace("\"b\"", "\"x\\u0000b\"")),
            tuple("JSON string at /a/b/0", sent.replace("\"c\"", "\"x\\u0000c\"")),
            tuple("JSON string at /a/b/1", sent.replace("\"de\"", "\"d\\u0000e\"")),
            tuple("JSON key at /n", sent.replace("\"n\"", "\"x\\u0000n\"")),
            tuple("JSON key at /s", sent.replace("\"s\"", "\"x\\u0000s\"")),
            tuple("JSON string at /s", sent.replace("q\\\"r", "q\\u0000r")),
            tuple("JSON key at /t", sent.replace("\"t\"", "\"x\\u0000t\"")));
  }

  @Test
  void a_structured_json_media_type_is_read_as_json() {
    String sent = "{'k':'v1'}".replace('\'', '"');

    assertThat(replays.of(aRequest("POST", "/pay", "application/merchant+json", sent)))
        .extracting(ANulReplay::where, ANulReplay::body)
        .containsExactly(
            tuple("JSON key at /k", sent.replace("\"k\"", "\"x\\u0000k\"")),
            tuple("JSON string at /k", sent.replace("\"v1\"", "\"v\\u00001\"")));
  }

  @Test
  void a_request_with_no_query_and_no_body_carries_no_value_to_replay() {
    assertThat(replays.of(aRequest("GET", "/pay/pi_1", null, null))).isEmpty();
  }

  @Test
  void a_body_of_a_media_type_no_nul_can_be_placed_in_is_refused_rather_than_passed_over() {
    assertThatThrownBy(() -> replays.of(aRequest("POST", "/pay", "text/xml", "<a>b</a>")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith(TheNulReplaysOfARequest.A_BODY_NO_NUL_CAN_BE_PLACED_IN);
  }

  private static ARecordedWireRequest aRequest(
      String method, String path, @Nullable String contentType, @Nullable String body) {
    SequencedMap<String, String> headers = new LinkedHashMap<>();
    if (contentType != null) {
      headers.put("Content-Type", contentType);
    }
    return new ARecordedWireRequest(ProviderId.of("grow"), method, path, headers, body);
  }

  private static String base64(String credentials) {
    return Base64.getEncoder().encodeToString(credentials.getBytes(UTF_8));
  }
}
