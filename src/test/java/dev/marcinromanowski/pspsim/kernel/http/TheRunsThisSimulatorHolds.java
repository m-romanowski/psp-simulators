package dev.marcinromanowski.pspsim.kernel.http;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRuns;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class TheRunsThisSimulatorHolds implements TestRuns {

  private final Set<TestRunId> held = new LinkedHashSet<>();

  public TheRunsThisSimulatorHolds(String... held) {
    for (String run : held) {
      this.held.add(TestRunId.of(run));
    }
  }

  @Override
  public void register(TestRunId testRunId) {
    held.add(testRunId);
  }

  @Override
  public boolean exists(TestRunId testRunId) {
    return held.contains(testRunId);
  }

  @Override
  public List<TestRunId> all() {
    return new ArrayList<>(held);
  }

  @Override
  public int forget(TestRunId testRunId) {
    return held.remove(testRunId) ? 1 : 0;
  }
}
