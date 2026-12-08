package dev.marcinromanowski.pspsim.kernel.smoke;

import dev.marcinromanowski.pspsim.kernel.ThisSimulatorsOwnAddresses;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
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

  private static final String JSON = "application/json";

  private static final Pattern A_STRAY_PERCENT = Pattern.compile("%(?![0-9A-Fa-f]{2})");

  private static final Pattern A_JSON_ESCAPE = Pattern.compile("\\\\u([0-9A-Fa-f]{4})");

  private final CheckTransport wire;

  public SmokeNamespace(CheckTransport wire) {
    this.wire = wire;
  }

  @Override
  public CheckResponse send(CheckRequest request) {
    return wire.send(stamped(refused(request)));
  }

  private static CheckRequest refused(CheckRequest request) {
    String body = request.body();
    if (namesARunOfItsOwn(request.path())
        || (body != null && decoded(unescaped(body)).contains(FIELD))) {
      throw new IllegalStateException(A_CHECK_NAMES_NO_RUN_OF_ITS_OWN);
    }
    return request;
  }

  private static boolean namesARunOfItsOwn(String path) {
    String route = routeOf(path);
    if (path.startsWith(CONTROL_ROUTES) != ThisSimulatorsOwnAddresses.isUnder(route, CONTROL_API)) {
      return true;
    }
    boolean ownAddress = ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt(route);
    for (String part : path.split("[?&]", -1)) {
      String[] pair = part.split("=", 2);
      String name = decoded(pair[0]);
      String value = pair.length == 1 ? "" : decoded(pair[1]);
      if ((name + "=" + value).contains(FIELD)
          && (ownAddress || !name.equals(FIELD) || !value.equals(RUN.value()))) {
        return true;
      }
    }
    return false;
  }

  private static String routeOf(String path) {
    Deque<String> segments = new ArrayDeque<>();
    for (String segment : decoded(path.split("\\?", 2)[0]).split("/", -1)) {
      String named = segment.split(";", 2)[0];
      if (named.equals("..")) {
        segments.pollLast();
      } else if (!named.isEmpty() && !named.equals(".")) {
        segments.addLast(named);
      }
    }
    return "/" + String.join("/", segments);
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

  private static CheckRequest stamped(CheckRequest request) {
    return new CheckRequest(request.method(), pathOf(request), request.headers(), bodyOf(request))
        .carrying(TestRunHeader.NAME, RUN.value());
  }

  private static String pathOf(CheckRequest request) {
    if (!request.path().startsWith(CONTROL_ROUTES)) {
      return request.path();
    }
    String separator = request.path().contains("?") ? "&" : "?";
    return request.path() + separator + FIELD + "=" + RUN.value();
  }

  private static @Nullable String bodyOf(CheckRequest request) {
    String body = request.body();
    if (!request.path().startsWith(CONTROL_ROUTES)) {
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
