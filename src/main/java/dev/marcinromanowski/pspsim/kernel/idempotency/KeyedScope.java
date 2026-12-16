package dev.marcinromanowski.pspsim.kernel.idempotency;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

public record KeyedScope(Map<String, String> dimensions) {

  public static final KeyedScope NONE = new KeyedScope(Map.of());

  public static final String OPERATION = "operation";

  public KeyedScope {
    dimensions = Collections.unmodifiableSortedMap(new TreeMap<>(Map.copyOf(dimensions)));
  }
}
