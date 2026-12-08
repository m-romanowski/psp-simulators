package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SetupStepRequestTest {

  private static final TestRunId RUN = TestRunId.of("run-a");

  @Test
  void a_request_keeps_the_fields_a_tester_supplied_verbatim_and_in_their_order() {
    LinkedHashMap<String, String> supplied = new LinkedHashMap<>();
    supplied.put("url", " https://merchant.example/pix ");
    supplied.put("eventTypes", "");
    supplied.put("enabled", "false");

    SetupStepRequest request =
        SetupStepRequest.of(RUN, " merchant-1 ", " pix-webhook ", supplied, ObjectOrigin.UI);
    supplied.clear();

    assertThat(request.testRunId()).isEqualTo(RUN);
    assertThat(request.accountId()).isEqualTo("merchant-1");
    assertThat(request.step()).isEqualTo("pix-webhook");
    assertThat(request.askedBy()).isEqualTo(ObjectOrigin.UI);
    assertThat(request.fields().keySet()).containsExactly("url", "eventTypes", "enabled");
    assertThat(request.fields())
        .containsEntry("url", " https://merchant.example/pix ")
        .containsEntry("eventTypes", "")
        .containsEntry("enabled", "false");
    assertThatThrownBy(() -> request.fields().put("secret", "x"))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void a_request_with_no_body_carries_no_field() {
    assertThat(
            SetupStepRequest.of(RUN, "merchant-1", "pix-key", null, ObjectOrigin.CONTROL_API)
                .fields())
        .isEmpty();
  }

  @Test
  void a_field_whose_value_is_not_a_string_is_refused_by_name() {
    Map<String, String> supplied = new HashMap<>();
    supplied.put("url", null);

    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN, "merchant-1", "pix-webhook", supplied, ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "field url carries no value, and the fields of a setup step are a JSON object whose"
                + " every value is a string");
  }

  @Test
  void a_request_names_an_account_a_row_can_carry() {
    assertThatThrownBy(
            () -> SetupStepRequest.of(RUN, "  ", "pix-key", Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "name the account the step is performed for: a one-time setup belongs to one account"
                + " this test run configures, and this request names none");
    assertThatThrownBy(
            () -> SetupStepRequest.of(RUN, null, "pix-key", Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("name the account the step is performed for");
    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN, "merchant\u00001", "pix-key", Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "accountId contains a NUL character (U+0000), and no PostgreSQL text column this"
                + " simulator keeps a value in can hold one");
    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN, "m".repeat(129), "pix-key", Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("accountId must be at most 128 characters");
  }

  @Test
  void a_request_names_a_step_and_field_keys_a_row_can_carry() {
    assertThatThrownBy(
            () -> SetupStepRequest.of(RUN, "merchant-1", " ", Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "name the step to perform by the key the setup read gives it, and this request names"
                + " none");
    assertThatThrownBy(
            () -> SetupStepRequest.of(RUN, "merchant-1", null, Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("name the step to perform");
    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN, "merchant-1", "pix\u0000key", Map.of(), ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "step contains a NUL character (U+0000), and no PostgreSQL text column this simulator"
                + " keeps a value in can hold one");
    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN,
                    "merchant-1",
                    "pix-webhook",
                    Map.of("u\u0000rl", "https://merchant.example"),
                    ObjectOrigin.CONTROL_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "the key of a field contains a NUL character (U+0000), and no PostgreSQL text column"
                + " this simulator keeps a value in can hold one");
  }

  @Test
  void a_value_holding_a_nul_is_left_to_the_provider_that_judges_the_field() {
    assertThat(
            SetupStepRequest.of(
                    RUN,
                    "merchant-1",
                    "pix-webhook",
                    Map.of("url", "https://merchant.example/\u0000"),
                    ObjectOrigin.CONTROL_API)
                .fields())
        .containsEntry("url", "https://merchant.example/\u0000");
  }

  @Test
  void only_a_screen_or_the_control_api_performs_a_step_through_this_port() {
    for (ObjectOrigin askedBy : List.of(ObjectOrigin.UI, ObjectOrigin.CONTROL_API)) {
      assertThat(SetupStepRequest.of(RUN, "merchant-1", "pix-key", Map.of(), askedBy).askedBy())
          .isEqualTo(askedBy);
    }
    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN, "merchant-1", "pix-key", Map.of(), ObjectOrigin.PROVIDER_API))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "a client's request reaches a setup step through the provider's own route, which checks"
                + " the credential that route publishes, so a request that arrived that way is never"
                + " performed through this port");
    assertThatThrownBy(
            () ->
                SetupStepRequest.of(
                    RUN, "merchant-1", "pix-key", Map.of(), ObjectOrigin.SCHEDULED_JOB))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "the delivery queue moves the callbacks a payment has already caused and sets nothing"
                + " up, so no scheduled job performs a setup step through this port");
  }
}
