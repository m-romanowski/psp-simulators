package dev.marcinromanowski.pspsim.kernel.routing;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;

public final class TheRunARequestNames {

  private TheRunARequestNames() {}

  public static @Nullable String inItsQuery(HttpServletRequest request) {
    return inTheQuery(request.getQueryString());
  }

  static @Nullable String inTheQuery(@Nullable String query) {
    if (query == null) {
      return null;
    }
    for (String pair : query.split("&", -1)) {
      String[] nameAndValue = pair.split("=", 2);
      if (TestRunId.THE_PARAMETER_A_REQUEST_NAMES_IT_IN.equals(decoded(nameAndValue[0]))) {
        return nameAndValue.length > 1 ? decoded(nameAndValue[1]) : "";
      }
    }
    return null;
  }

  private static String decoded(String part) {
    try {
      return URLDecoder.decode(part, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException malformed) {
      return part;
    }
  }
}
