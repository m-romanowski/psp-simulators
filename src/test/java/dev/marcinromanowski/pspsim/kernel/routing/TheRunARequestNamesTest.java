package dev.marcinromanowski.pspsim.kernel.routing;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class TheRunARequestNamesTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "testRunId=run-a|run-a",
        "l=x&testRunId=run-a&testRunId=run-b|run-a",
        "testRunId=run%2Da|run-a",
        "test%52unId=run-a|run-a",
        "testRunId=|''",
        "testRunId|''",
        "testRunId=%zz|%zz"
      })
  void the_run_is_the_first_one_its_query_names(String query, String named) {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/page");
    request.setQueryString(query);

    assertThat(TheRunARequestNames.inItsQuery(request)).isEqualTo(named);
  }

  @Test
  void a_query_naming_no_run_and_a_request_with_no_query_name_none() {
    MockHttpServletRequest withoutIt = new MockHttpServletRequest("POST", "/page");
    withoutIt.setQueryString("testRunIds=run-a&l=x");

    assertThat(TheRunARequestNames.inItsQuery(withoutIt)).isNull();
    assertThat(TheRunARequestNames.inItsQuery(new MockHttpServletRequest("POST", "/page")))
        .isNull();
  }

  @Test
  void a_run_named_only_in_the_form_body_is_not_read() {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/page");
    request.setContentType("application/x-www-form-urlencoded");
    request.setContent("testRunId=run-a".getBytes(StandardCharsets.UTF_8));
    request.addParameter("testRunId", "run-a");

    assertThat(request.getParameter("testRunId")).isEqualTo("run-a");
    assertThat(TheRunARequestNames.inItsQuery(request)).isNull();
  }
}
