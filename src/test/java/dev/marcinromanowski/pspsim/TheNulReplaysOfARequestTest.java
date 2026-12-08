package dev.marcinromanowski.pspsim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TheNulReplaysOfARequestTest {

  private final TheNulReplaysOfARequest replays =
      new TheNulReplaysOfARequest(JsonMapper.builder().build());

  @Test
  void a_nul_takes_the_middle_character_so_a_length_check_passes_and_never_an_end_a_trim_drops() {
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
  void every_query_parameter_is_replayed_once_with_a_nul_and_every_other_byte_as_it_was_sent() {
    assertThat(replays.of(aRequest("GET", "/pay?a=1&&b=t%C3%B3w", null, null)))
        .extracting(ANulReplay::where, ANulReplay::path)
        .containsExactly(
            tuple("query parameter a", "/pay?a=x%001&&b=t%C3%B3w"),
            tuple("query parameter b", "/pay?a=1&&b=t%00w"));
  }

  @Test
  void every_form_field_is_replayed_once_with_a_nul_and_the_other_fields_as_they_were_sent() {
    String sent = "x=1&card%5Bno%5D=hello%20world";

    assertThat(
            replays.of(
                aRequest(
                    "POST", "/pay?q=1", "application/x-www-form-urlencoded; charset=UTF-8", sent)))
        .extracting(ANulReplay::where, ANulReplay::path, ANulReplay::body)
        .containsExactly(
            tuple("query parameter q", "/pay?q=x%001", sent),
            tuple("form field x", "/pay?q=1", sent.replace("x=1", "x=x%001")),
            tuple("form field card[no]", "/pay?q=1", sent.replace("%20", "%00")));
  }

  @Test
  void every_json_string_nested_or_in_an_array_is_replayed_once_and_nothing_else_is_rewritten() {
    String sent =
        "{ 'a': {'b': ['c', 'de']}, 'n': 10.50, 's': 'q\\'r', 't': true }".replace('\'', '"');

    assertThat(replays.of(aRequest("POST", "/pay", "application/json", sent)))
        .extracting(ANulReplay::where, ANulReplay::body)
        .containsExactly(
            tuple("JSON string at /a/b/0", sent.replace("\"c\"", "\"x\\u0000c\"")),
            tuple("JSON string at /a/b/1", sent.replace("\"de\"", "\"d\\u0000e\"")),
            tuple("JSON string at /s", sent.replace("q\\\"r", "q\\u0000r")));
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
    return new ARecordedWireRequest(ProviderId.of("grow"), method, path, headers, body, 200);
  }
}
