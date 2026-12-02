package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.routing.InboundRoute;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;

public record AutraApiCall(
    String method,
    InboundRoute route,
    Map<String, List<String>> headers,
    Map<String, List<String>> query,
    String rawBody) {

  public AutraApiCall {
    headers = deeplyImmutable(headers);
    query = deeplyImmutable(query);
  }

  public static AutraApiCall of(
      String method,
      String path,
      Map<String, List<String>> headers,
      Map<String, List<String>> query,
      String rawBody) {
    return new AutraApiCall(method, InboundRoute.notAliased(path), headers, query, rawBody);
  }

  public String path() {
    return route.calledUrl();
  }

  public Optional<AutraJson.JsonObject> body() {
    return AutraJsonReader.objectIn(rawBody);
  }

  public boolean carriesABody() {
    return !rawBody.isBlank();
  }

  public Optional<String> header(String name) {
    for (Map.Entry<String, List<String>> sent : headers.entrySet()) {
      if (sent.getKey().equalsIgnoreCase(name)) {
        for (String value : sent.getValue()) {
          if (!value.isBlank()) {
            return Optional.of(value);
          }
        }
      }
    }
    return Optional.empty();
  }

  public Optional<String> queryParameter(String name) {
    List<String> sent = query.get(name);
    if (sent == null) {
      return Optional.empty();
    }
    for (String value : sent) {
      if (!value.isBlank()) {
        return Optional.of(value);
      }
    }
    return Optional.empty();
  }

  public boolean namesTheQueryParameter(String name) {
    return query.containsKey(name);
  }

  private static SequencedMap<String, List<String>> deeplyImmutable(
      Map<String, List<String>> values) {
    LinkedHashMap<String, List<String>> inTheOrderTheCallerSentThem = new LinkedHashMap<>();
    values.forEach((name, sent) -> inTheOrderTheCallerSentThem.put(name, List.copyOf(sent)));
    return Collections.unmodifiableSequencedMap(inTheOrderTheCallerSentThem);
  }
}
