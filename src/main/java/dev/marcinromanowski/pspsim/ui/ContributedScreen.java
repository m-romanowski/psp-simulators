package dev.marcinromanowski.pspsim.ui;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

public record ContributedScreen(
    String provider,
    String screen,
    String label,
    RailGroup group,
    int order,
    @Nullable String switchLabel) {

  public static final String WHERE_THEY_LIVE = "src/main/resources/templates/extensions/";

  public String file() {
    return WHERE_THEY_LIVE + provider + "/" + screen + ".html";
  }

  public String path() {
    return ContributedScreenController.UNDER + provider + "/" + screen;
  }

  public String view() {
    return "extensions/" + provider + "/" + screen;
  }

  public String asAScreenNamesItself() {
    return "x/" + provider + "/" + screen;
  }

  public String theTabItSharesWith() {
    return provider + "/" + asARailIsRead(label);
  }

  static String asARailIsRead(String label) {
    return label.strip().toLowerCase(Locale.ROOT);
  }
}
