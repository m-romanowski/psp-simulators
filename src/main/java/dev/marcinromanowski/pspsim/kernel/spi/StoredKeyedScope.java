package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedScope;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public final class StoredKeyedScope {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final TypeReference<Map<String, String>> DIMENSIONS = new TypeReference<>() {};

  private StoredKeyedScope() {}

  public static String encoded(KeyedScope scope) {
    return JSON.writeValueAsString(scope.dimensions());
  }

  public static KeyedScope decoded(String stored) {
    return new KeyedScope(JSON.readValue(stored, DIMENSIONS));
  }
}
