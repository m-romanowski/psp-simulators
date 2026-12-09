package dev.marcinromanowski.pspsim.provider.autra.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutraBodyTest {
  @Test
  void restoring_a_stored_answer_keeps_its_original_bytes_and_exposes_parsed_audit_fields() {
    String original = " { \"id\" : \"żółć\", \"amount\": 20.00 } \n";
    AutraBody body = AutraBody.restored(201, original);
    assertThat(body.httpStatus()).isEqualTo(201);
    assertThat(body.bytes()).containsExactly(original.getBytes(StandardCharsets.UTF_8));
    assertThat(body.text()).isEqualTo(original);
    assertThat(body.contentType()).isEqualTo("application/json");
    assertThat(body.fields()).containsEntry("id", List.of("żółć"));
    assertThat(body.asAKeyedAnswer()).isNotNull();
    assertThatThrownBy(() -> AutraBody.restored(200, "[]"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not a JSON object");
    assertThat(AutraBody.nothingRendered().bytes()).isEmpty();
    assertThat(AutraBody.nothingRendered().text()).isEmpty();
    assertThat(AutraBody.nothingRendered().contentType()).isNull();
    assertThat(AutraBody.nothingRendered().fields()).isEmpty();
    assertThat(AutraBody.nothingRendered().asAKeyedAnswer()).isNull();
  }
}
