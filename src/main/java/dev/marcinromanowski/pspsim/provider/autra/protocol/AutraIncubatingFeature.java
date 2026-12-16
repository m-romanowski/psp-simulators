package dev.marcinromanowski.pspsim.provider.autra.protocol;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public enum AutraIncubatingFeature {
  REVERSAL_CORRELATION("reversal-correlation"),

  REVERSAL_EVENT_FILTER("reversal-event-filter");

  public static final String SETTING = "incubating";

  public static final String BOTH_FEATURES_SEPARATED_THE_WAY_THIS_BOX_READS_THEM =
      "reversal-correlation,reversal-event-filter";

  private final String featureName;

  AutraIncubatingFeature(String featureName) {
    this.featureName = featureName;
  }

  public String featureName() {
    return featureName;
  }

  public static Set<AutraIncubatingFeature> of(String propertyPrefix, @Nullable String configured) {
    Set<AutraIncubatingFeature> named = EnumSet.noneOf(AutraIncubatingFeature.class);
    if (configured == null) {
      return named;
    }
    for (String part : configured.split(",", -1)) {
      String name = part.strip();
      if (!name.isEmpty()) {
        named.add(named(propertyPrefix, name));
      }
    }
    return named;
  }

  public static Set<AutraIncubatingFeature> stored(List<String> constants) {
    return constants.stream()
        .map(AutraIncubatingFeature::valueOf)
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(AutraIncubatingFeature.class)));
  }

  public static String written(Set<AutraIncubatingFeature> features) {
    return features.stream()
        .sorted()
        .map(AutraIncubatingFeature::featureName)
        .collect(Collectors.joining(","));
  }

  private static AutraIncubatingFeature named(String propertyPrefix, String name) {
    for (AutraIncubatingFeature feature : values()) {
      if (feature.featureName.equals(name)) {
        return feature;
      }
    }
    throw new IllegalArgumentException(
        propertyPrefix
            + SETTING
            + " names "
            + name
            + ", which is no feature provider autra has announced and this simulator incubates. It"
            + " takes these, separated by commas: "
            + written(EnumSet.allOf(AutraIncubatingFeature.class)));
  }
}
