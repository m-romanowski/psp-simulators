package dev.marcinromanowski.pspsim;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckRequest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;

public record ARecordedWireRequest(
    ProviderId provider,
    String method,
    String path,
    SequencedMap<String, String> headers,
    @Nullable String body,
    int answeredWith) {

  public ARecordedWireRequest {
    headers = Collections.unmodifiableSequencedMap(new LinkedHashMap<>(headers));
  }

  public ARecordedWireRequest(ProviderId provider, CheckRequest sent, int answeredWith) {
    this(
        provider,
        sent.method(),
        sent.path(),
        new LinkedHashMap<>(sent.headers()),
        sent.body(),
        answeredWith);
  }

  public static String theRouteOf(String path) {
    int query = path.indexOf('?');
    return query < 0 ? path : path.substring(0, query);
  }

  public @Nullable String header(String name) {
    for (Map.Entry<String, String> carried : headers.entrySet()) {
      if (carried.getKey().equalsIgnoreCase(name)) {
        return carried.getValue();
      }
    }
    return null;
  }

  public String route() {
    return theRouteOf(path);
  }

  public @Nullable String query() {
    int query = path.indexOf('?');
    return query < 0 ? null : path.substring(query + 1);
  }

  public String said() {
    return method + " " + path;
  }
}
