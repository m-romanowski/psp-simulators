package dev.marcinromanowski.pspsim.kernel.smoke;

import dev.marcinromanowski.pspsim.kernel.ThisSimulatorsOwnAddresses;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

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

  static final String A_CONTROL_BODY_IT_CANNOT_STAMP =
      "a compatibility check sends the control API a JSON object, or no body on GET and DELETE";

  static final String A_BODY_IT_CANNOT_READ =
      "a compatibility check sends a body the namespace can read, under one content type, in"
          + " UTF-8 and never multipart";

  private static final String CONTENT_TYPE = "Content-Type";

  private static final String JSON = "application/json";

  private static final String FORM = "application/x-www-form-urlencoded";

  private static final String MULTIPART = "multipart/";

  private static final String CHARSET = "charset";

  private static final String UTF_8 = "utf-8";

  private static final String SCOPE = "scope";

  private static final String ONE_RUN = "TEST_RUN";

  private static final JsonMapper CONTROL_BODIES =
      JsonMapper.builder()
          .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
          .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
          .build();

  private final CheckTransport wire;

  public SmokeNamespace(CheckTransport wire) {
    this.wire = wire;
  }

  @Override
  public CheckResponse send(CheckRequest request) {
    boolean control = isAControlRoute(request.path());
    String mediaType = mediaTypeOf(request.headers());
    String body =
        control
            ? controlBody(request.method(), request.body(), mediaType)
            : providerBody(request.body(), mediaType);
    return wire.send(
        new CheckRequest(request.method(), pathOf(request, control), request.headers(), body)
            .carrying(TestRunHeader.NAME, RUN.value()));
  }

  private static boolean isAControlRoute(String path) {
    String[] routeAndQuery = path.split("\\?", 2);
    String route = routeAndQuery[0];
    if (path.contains("#") || path.contains("\\") || !isCanonical(route)) {
      throw new IllegalStateException(AN_ADDRESS_IT_CANNOT_STAMP);
    }
    boolean control = ThisSimulatorsOwnAddresses.isUnder(route, CONTROL_API);
    if (!control && ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt(route)) {
      throw new IllegalStateException(AN_ADDRESS_IT_CANNOT_STAMP);
    }
    if (routeAndQuery.length == 2) {
      refuseAnyRunNamedIn(routeAndQuery[1], control, AN_ADDRESS_IT_CANNOT_STAMP);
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

  private static String pathOf(CheckRequest request, boolean control) {
    if (!control) {
      return request.path();
    }
    String separator = request.path().contains("?") ? "&" : "?";
    return request.path() + separator + FIELD + "=" + RUN.value();
  }

  private static @Nullable String mediaTypeOf(Map<String, String> headers) {
    String named = null;
    for (Map.Entry<String, String> header : headers.entrySet()) {
      if (header.getKey().equalsIgnoreCase(CONTENT_TYPE)) {
        if (named != null) {
          throw new IllegalStateException(A_BODY_IT_CANNOT_READ);
        }
        String[] typeAndParameters = header.getValue().toLowerCase(Locale.ROOT).split(";", -1);
        named = typeAndParameters[0].strip();
        for (String parameter : typeAndParameters) {
          String[] nameAndValue = parameter.split("=", 2);
          if (nameAndValue[0].strip().equals(CHARSET)
              && !nameAndValue[nameAndValue.length - 1].strip().equals(UTF_8)) {
            throw new IllegalStateException(A_BODY_IT_CANNOT_READ);
          }
        }
      }
    }
    if (named != null && named.startsWith(MULTIPART)) {
      throw new IllegalStateException(A_BODY_IT_CANNOT_READ);
    }
    return named;
  }

  private static @Nullable String providerBody(@Nullable String body, @Nullable String mediaType) {
    if (body != null && FORM.equals(mediaType)) {
      refuseAnyRunNamedIn(body, false, A_BODY_IT_CANNOT_READ);
    }
    return body;
  }

  private static @Nullable String controlBody(
      String method, @Nullable String body, @Nullable String mediaType) {
    if (body == null && (method.equals("GET") || method.equals("DELETE"))) {
      return null;
    }
    if (body == null || !JSON.equals(mediaType)) {
      throw new IllegalStateException(A_CONTROL_BODY_IT_CANNOT_STAMP);
    }
    JsonNode read;
    try {
      read = CONTROL_BODIES.readTree(body);
    } catch (JacksonException notJson) {
      throw new IllegalStateException(A_CONTROL_BODY_IT_CANNOT_STAMP, notJson);
    }
    if (!(read instanceof ObjectNode members)) {
      throw new IllegalStateException(A_CONTROL_BODY_IT_CANNOT_STAMP);
    }
    refuseAnyRunNamedIn(members);
    ObjectNode stamped = CONTROL_BODIES.createObjectNode().put(FIELD, RUN.value());
    stamped.setAll(members);
    return CONTROL_BODIES.writeValueAsString(stamped);
  }

  private static void refuseAnyRunNamedIn(JsonNode node) {
    for (Map.Entry<String, JsonNode> member : node.properties()) {
      String name = member.getKey().toLowerCase(Locale.ROOT);
      JsonNode held = member.getValue();
      if (name.contains(A_RUN_FIELD)
          || (name.equals(SCOPE) && !(held.isString() && held.stringValue().equals(ONE_RUN)))) {
        throw new IllegalStateException(A_CHECK_NAMES_NO_RUN_OF_ITS_OWN);
      }
    }
    for (JsonNode held : node.values()) {
      refuseAnyRunNamedIn(held);
    }
  }
}
