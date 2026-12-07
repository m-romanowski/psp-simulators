package dev.marcinromanowski.pspsim.kernel.testrun;

import org.jspecify.annotations.Nullable;

public final class WhereAPayerPageIsRecorded {

  private final TestRunId testRunId;
  private final @Nullable TestRunResolutionRule rule;

  private WhereAPayerPageIsRecorded(TestRunId testRunId, @Nullable TestRunResolutionRule rule) {
    this.testRunId = testRunId;
    this.rule = rule;
  }

  public static WhereAPayerPageIsRecorded underItsObject(TestRunId theRunHoldingIt) {
    return new WhereAPayerPageIsRecorded(
        TestRunId.storableNamespace(theRunHoldingIt), TestRunResolutionRule.OBJECT_CORRELATION);
  }

  public static WhereAPayerPageIsRecorded underTheRunItNamed(@Nullable String named) {
    return new WhereAPayerPageIsRecorded(
        TestRunId.theRunARowAboutThisRequestBelongsTo(named, TestRunId.UNKNOWN), null);
  }

  public TestRunId testRunId() {
    return testRunId;
  }

  public @Nullable TestRunResolutionRule rule() {
    return rule;
  }
}
