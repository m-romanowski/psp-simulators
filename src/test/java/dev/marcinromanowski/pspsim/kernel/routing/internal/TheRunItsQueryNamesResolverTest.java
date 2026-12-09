package dev.marcinromanowski.pspsim.kernel.routing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import dev.marcinromanowski.pspsim.kernel.routing.TheRunItsQueryNames;
import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.ServletWebRequest;

class TheRunItsQueryNamesResolverTest {

  private final TheRunItsQueryNamesResolver resolver = new TheRunItsQueryNamesResolver();

  @Test
  void it_binds_the_run_a_route_takes_and_no_other_parameter() throws NoSuchMethodException {
    assertThat(resolver.supportsParameter(parameter(0))).isTrue();
    assertThat(resolver.supportsParameter(parameter(1))).isFalse();
  }

  @Test
  void it_binds_the_run_the_query_names_and_not_one_the_form_names() throws NoSuchMethodException {
    MockHttpServletRequest asked = new MockHttpServletRequest("POST", "/page");
    asked.setQueryString("testRunId=run-a");
    asked.addParameter("testRunId", "run-b");

    TheRunItsQueryNames named =
        resolver.resolveArgument(parameter(0), null, new ServletWebRequest(asked), null);

    assertThat(named.value()).isEqualTo("run-a");
  }

  @Test
  void a_request_that_is_no_servlet_request_names_no_run() throws NoSuchMethodException {
    TheRunItsQueryNames named =
        resolver.resolveArgument(parameter(0), null, mock(NativeWebRequest.class), null);

    assertThat(named.value()).isNull();
  }

  private static MethodParameter parameter(int index) throws NoSuchMethodException {
    Method route =
        TheRunItsQueryNamesResolverTest.class.getDeclaredMethod(
            "aRoute", TheRunItsQueryNames.class, String.class);
    return new MethodParameter(route, index);
  }

  static void aRoute(TheRunItsQueryNames named, @Nullable String other) {}
}
