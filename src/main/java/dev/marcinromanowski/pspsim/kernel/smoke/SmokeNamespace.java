package dev.marcinromanowski.pspsim.kernel.smoke;

import dev.marcinromanowski.pspsim.kernel.ThisSimulatorsOwnAddresses;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class SmokeNamespace implements CheckTransport {

  public static final TestRunId RUN = TestRunId.of("smoke");

  public static final String FIELD = "testRunId";

  public static final String CONTROL_ROUTES = "/__simulator/";

  private static final String CONTROL_API = ThisSimulatorsOwnAddresses.THE_CONTROL_API;

  static final String A_CHECK_NAMES_NO_RUN_OF_ITS_OWN =
      "a compatibility check may not name a test run; the namespace stamps every request";

  static final String AN_ADDRESS_IT_CANNOT_STAMP =
      "a compatibility check sends a canonical address on a provider route or the control API";

  private static final String A_RUN_FIELD = "testrunid";

  private static final String JSON = "application/json";

  private static final Pattern A_STRAY_PERCENT = Pattern.compile("%(?![0-9A-Fa-f]{2})");

  private static final Pattern A_JSON_ESCAPE = Pattern.compile("\\\\u([0-9A-Fa-f]{4})");

  private final CheckTransport wire;

  public SmokeNamespace(CheckTransport wire) {
    this.wire = wire;
  }

  @Override
  public CheckResponse send(CheckRequest request) {
    boolean control = isAControlRoute(request.path());
    String body = request.body();
    if (body != null && decoded(unescaped(body)).contains(FIELD)) {
      throw new IllegalStateException(A_CHECK_NAMES_NO_RUN_OF_ITS_OWN);
    }
    return wire.send(stamped(request, control));
  }

  private static boolean isAControlRoute(String path) {
    int opensTheQuery = path.indexOf('?');
    String route = opensTheQuery < 0 ? path : path.substring(0, opensTheQuery);
    if (path.contains("#") || path.contains("\\") || !isCanonical(route)) {
      throw new IllegalStateException(AN_ADDRESS_IT_CANNOT_STAMP);
    }
    boolean control = ThisSimulatorsOwnAddresses.isUnder(route, CONTROL_API);
    if (!control && ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt(route)) {
      throw new IllegalStateException(AN_ADDRESS_IT_CANNOT_STAMP);
    }
    if (opensTheQuery >= 0) {
      refuseAnyRunNamedIn(path.substring(opensTheQuery + 1), control, AN_ADDRESS_IT_CANNOT_STAMP);
    }
    return control;
  }

  private static boolean isCanonical(String route) {
    if (route.contains(";")
        || route.contains("//")
        || route.toLowerCase(Locale.ROOT).contains("%2e")) {
      return false;
    }
    String[] segments = route.substring(1).split("/", -1);
    if (segments[0].contains("%")) {
      return false;
    }
    for (String segment : segments) {
      if (segment.equals(".") || segment.equals("..")) {
        return false;
      }
    }
    return true;
  }

  private static void refuseAnyRunNamedIn(String fields, boolean control, String undecodable) {
    for (String field : fields.split("&", -1)) {
      String[] pair = field.split("=", 2);
      String name = formDecoded(pair[0], undecodable);
      if (name.toLowerCase(Locale.ROOT).contains(A_RUN_FIELD)
          && (control
              || !name.equals(FIELD)
              || pair.length == 1
              || !formDecoded(pair[1], undecodable).equals(RUN.value()))) {
        throw new IllegalStateException(A_CHECK_NAMES_NO_RUN_OF_ITS_OWN);
      }
    }
  }

  private static String formDecoded(String text, String undecodable) {
    try {
      return URLDecoder.decode(text, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException notAnEscape) {
      throw new IllegalStateException(undecodable, notAnEscape);
    }
  }

  private static String unescaped(String body) {
    return A_JSON_ESCAPE
        .matcher(body)
        .replaceAll(
            escape ->
                Matcher.quoteReplacement(
                    Character.toString(Integer.parseInt(escape.group(1), 16))));
  }

  private static String decoded(String text) {
    return URLDecoder.decode(
        A_STRAY_PERCENT.matcher(text).replaceAll("%25"), StandardCharsets.UTF_8);
  }

  private static CheckRequest stamped(CheckRequest request, boolean control) {
    return new CheckRequest(
            request.method(), pathOf(request, control), request.headers(), bodyOf(request, control))
        .carrying(TestRunHeader.NAME, RUN.value());
  }

  private static String pathOf(CheckRequest request, boolean control) {
    if (!control) {
      return request.path();
    }
    String separator = request.path().contains("?") ? "&" : "?";
    return request.path() + separator + FIELD + "=" + RUN.value();
  }

  private static @Nullable String bodyOf(CheckRequest request, boolean control) {
    String body = request.body();
    if (!control) {
      return body;
    }
    if (body == null || !JSON.equals(request.headers().get("Content-Type"))) {
      return body;
    }
    String trimmed = body.strip();
    if (!trimmed.startsWith("{")) {
      return body;
    }
    String stamp = "\"" + FIELD + "\":\"" + RUN.value() + "\"";
    String rest = trimmed.substring(1).strip();
    return rest.startsWith("}") ? "{" + stamp + "}" : "{" + stamp + "," + rest;
  }
}
