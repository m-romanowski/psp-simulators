package dev.marcinromanowski.pspsim.documentation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.routing.TheRunARequestNames;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class TheRunAProviderReadsConventionTest {

  private static final Path COMPILED_MAIN = Path.of("build", "classes", "java", "main");

  private static final Path COMPILED_TEST = Path.of("build", "classes", "java", "test");

  private static final int THE_FEWEST_PROVIDER_CLASSES_A_WORKING_SWEEP_READS = 500;

  @Test
  void no_provider_route_binds_the_run_as_a_parameter_but_the_ones_whose_address_holds_it() {
    assertThat(TheRunAProviderReadsConvention.theProviderRoutesBindingTheRun(COMPILED_MAIN))
        .as(
            "this reads every route of a provider package and lists those binding a parameter"
                + " named testRunId; a bound parameter is read from a form body as well as from"
                + " the query, and only the routes whose own address carries the run may bind it")
        .containsExactlyInAnyOrderElementsOf(
            TheRunAProviderReadsConvention.THE_ROUTES_WHOSE_ADDRESS_HOLDS_THE_RUN);
  }

  @Test
  void no_provider_method_passes_the_run_name_straight_to_a_parameter_read() {
    TheRunAProviderReadsConvention.Verdict read =
        TheRunAProviderReadsConvention.theProviderMethodsPassingTheRunNameStraightToAParameterRead(
            COMPILED_MAIN);

    assertThat(read.classesRead())
        .as("a sweep reading a handful of classes is a broken classpath, not a clean build")
        .isGreaterThanOrEqualTo(THE_FEWEST_PROVIDER_CLASSES_A_WORKING_SWEEP_READS);
    assertThat(read.offences())
        .as(
            "this reads the compiled classes of the provider packages only, and flags a method"
                + " that loads the constant \"testRunId\" and makes getParameter or"
                + " getParameterValues on a servlet or web request its next call; such a read"
                + " takes a run a form body named, where the run a request names is read from its"
                + " query alone (kernel/routing/TheRunARequestNames.java)")
        .isEmpty();
  }

  @Test
  void the_detector_flags_a_method_passing_the_run_name_to_a_parameter_read_and_no_other() {
    TheRunAProviderReadsConvention.Verdict read =
        TheRunAProviderReadsConvention.theMethodsPassingTheRunNameStraightToAParameterReadIn(
            List.of(
                compiledTestClass(AReadOfTheRunAFormBodyCanFill.class),
                compiledTestClass(ReadsThatAreNotTheRunOffAFormBody.class)));

    assertThat(read.classesRead()).isEqualTo(2);
    assertThat(read.offences())
        .as(
            "a detector that flags nothing proves nothing about a provider tree it found clean,"
                + " so it must flag each spelling of the read it claims to catch and pass reads"
                + " of another name or through the query")
        .containsExactlyInAnyOrder(
            AReadOfTheRunAFormBodyCanFill.class.getName() + ".theRunByItsLiteral",
            AReadOfTheRunAFormBodyCanFill.class.getName() + ".theRunByItsConstant",
            AReadOfTheRunAFormBodyCanFill.class.getName() + ".everyRunItNamed");
  }

  private static Path compiledTestClass(Class<?> fixture) {
    return COMPILED_TEST.resolve(fixture.getName().replace('.', '/') + ".class");
  }

  static final class AReadOfTheRunAFormBodyCanFill {

    private AReadOfTheRunAFormBodyCanFill() {}

    static @Nullable String theRunByItsLiteral(HttpServletRequest request) {
      return request.getParameter("testRunId");
    }

    static @Nullable String theRunByItsConstant(HttpServletRequest request) {
      return request.getParameter(TestRunId.THE_PARAMETER_A_REQUEST_NAMES_IT_IN);
    }

    static String @Nullable [] everyRunItNamed(HttpServletRequest request) {
      return request.getParameterValues(TestRunId.THE_PARAMETER_A_REQUEST_NAMES_IT_IN);
    }
  }

  static final class ReadsThatAreNotTheRunOffAFormBody {

    private ReadsThatAreNotTheRunOffAFormBody() {}

    static @Nullable String anotherName(HttpServletRequest request) {
      return request.getParameter("charge");
    }

    static @Nullable String theRunFromTheQuery(HttpServletRequest request) {
      return TheRunARequestNames.inItsQuery(request);
    }
  }
}
