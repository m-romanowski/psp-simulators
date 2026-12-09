package dev.marcinromanowski.pspsim.ui;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RailDestination(
    RailGroup group,
    String label,
    String path,
    List<String> screens,
    int order,
    boolean theSelectionTravelsWithIt) {

  public RailDestination {
    screens = List.copyOf(screens);
  }

  public String opens() {
    return screens.getFirst();
  }

  public boolean isCurrentOn(@Nullable String screen) {
    return screen != null && screens.contains(screen);
  }
}
