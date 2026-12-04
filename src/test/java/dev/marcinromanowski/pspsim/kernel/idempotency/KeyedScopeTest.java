package dev.marcinromanowski.pspsim.kernel.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KeyedScopeTest {

  @Test
  void named_dimensions_are_immutable_and_ordered_independently_of_insertion_order() {
    Map<String, String> dimensions = new LinkedHashMap<>();
    dimensions.put("operation", "immediate");
    dimensions.put("accountUuid", "a");
    KeyedScope scope = new KeyedScope(dimensions);
    dimensions.put("operation", "reversal");

    assertThat(scope.dimensions().keySet()).containsExactly("accountUuid", "operation");
    assertThat(scope.dimensions()).containsEntry("operation", "immediate");
    assertThat(scope)
        .isEqualTo(new KeyedScope(Map.of("accountUuid", "a", "operation", "immediate")));
    assertThatThrownBy(() -> scope.dimensions().put("operation", "reversal"))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(KeyedScope.NONE.dimensions()).isEmpty();
  }
}
