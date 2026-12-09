package dev.marcinromanowski.pspsim.kernel.testrun;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class WhereAPayerPageIsRecordedTest {

  private static final TestRunId RUN = TestRunId.of("payer-page-run");

  @Test
  void a_page_that_found_its_object_is_recorded_under_that_objects_run_by_object_correlation() {
    WhereAPayerPageIsRecorded where = WhereAPayerPageIsRecorded.underItsObject(RUN);

    assertThat(where.testRunId()).isEqualTo(RUN);
    assertThat(where.rule()).isEqualTo(TestRunResolutionRule.OBJECT_CORRELATION);
  }

  @Test
  void no_object_is_held_under_the_reserved_run_so_none_can_file_a_page_there() {
    assertThatThrownBy(() -> WhereAPayerPageIsRecorded.underItsObject(TestRunId.UNKNOWN))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(TestRunId.theRefusalOfTheReservedId());
  }

  @Test
  void a_page_whose_object_is_unknown_is_recorded_under_the_run_its_request_named_by_no_rule() {
    WhereAPayerPageIsRecorded where = WhereAPayerPageIsRecorded.underTheRunItNamed(RUN.value());

    assertThat(where.testRunId()).isEqualTo(RUN);
    assertThat(where.rule()).isNull();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"  ", "not a run", "UNKNOWN"})
  void a_page_whose_request_names_no_run_a_row_can_hold_is_recorded_under_the_reserved_run(
      @Nullable String named) {
    WhereAPayerPageIsRecorded where = WhereAPayerPageIsRecorded.underTheRunItNamed(named);

    assertThat(where.testRunId()).isEqualTo(TestRunId.UNKNOWN);
    assertThat(where.rule()).isNull();
  }
}
