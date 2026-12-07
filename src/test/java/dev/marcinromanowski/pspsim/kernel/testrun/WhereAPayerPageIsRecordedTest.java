package dev.marcinromanowski.pspsim.kernel.testrun;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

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
}
