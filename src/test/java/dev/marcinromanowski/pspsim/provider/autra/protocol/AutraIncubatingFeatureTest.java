package dev.marcinromanowski.pspsim.provider.autra.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutraIncubatingFeatureTest {

  @Test
  void each_feature_is_named_as_the_configuration_writes_it() {
    assertThat(AutraIncubatingFeature.REVERSAL_CORRELATION.featureName())
        .isEqualTo("reversal-correlation");
    assertThat(AutraIncubatingFeature.REVERSAL_EVENT_FILTER.featureName())
        .isEqualTo("reversal-event-filter");
  }

  @Test
  void no_value_lists_no_feature_and_repeats_are_read_once() {
    assertThat(AutraIncubatingFeature.of("p.", null)).isEmpty();
    assertThat(AutraIncubatingFeature.of("p.", " , ,")).isEmpty();
    assertThat(
            AutraIncubatingFeature.of(
                "p.", "reversal-correlation,reversal-correlation , reversal-correlation"))
        .containsExactly(AutraIncubatingFeature.REVERSAL_CORRELATION);
  }

  @Test
  void a_feature_name_is_matched_exactly() {
    assertThatThrownBy(() -> AutraIncubatingFeature.of("p.", "Reversal-Correlation"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("p.incubating names Reversal-Correlation, which is no feature");
  }

  @Test
  void the_stored_constants_read_back_as_the_features_they_name() {
    assertThat(AutraIncubatingFeature.stored(List.of()).isEmpty()).isTrue();
    assertThat(AutraIncubatingFeature.stored(List.of("REVERSAL_EVENT_FILTER")))
        .containsExactly(AutraIncubatingFeature.REVERSAL_EVENT_FILTER);
  }

  @Test
  void the_features_are_written_in_declaration_order_whatever_order_they_are_held_in() {
    LinkedHashSet<AutraIncubatingFeature> held = new LinkedHashSet<>();
    held.add(AutraIncubatingFeature.REVERSAL_EVENT_FILTER);
    held.add(AutraIncubatingFeature.REVERSAL_CORRELATION);

    assertThat(AutraIncubatingFeature.written(held))
        .isEqualTo("reversal-correlation,reversal-event-filter");
    assertThat(AutraIncubatingFeature.written(new LinkedHashSet<>())).isEmpty();
  }
}
