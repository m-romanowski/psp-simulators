package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedScope;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StoredKeyedScopeTest {

  @Test
  void stored_dimensions_preserve_names_and_values_including_json_punctuation() {
    KeyedScope scope = new KeyedScope(Map.of("operation", "a\"b\\c", "accountUuid", "zażółć"));
    assertThat(StoredKeyedScope.encoded(scope))
        .isEqualTo("{\"accountUuid\":\"zażółć\",\"operation\":\"a\\\"b\\\\c\"}");
    assertThat(
            StoredKeyedScope.decoded("{\"operation\":\"a\\\"b\\\\c\",\"accountUuid\":\"zażółć\"}"))
        .isEqualTo(scope);
    assertThat(StoredKeyedScope.encoded(KeyedScope.NONE)).isEqualTo("{}");
    assertThat(StoredKeyedScope.decoded("{}")).isEqualTo(KeyedScope.NONE);
  }
}
