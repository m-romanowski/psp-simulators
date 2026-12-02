package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import org.jspecify.annotations.Nullable;

interface PixCheckoutCallbackConfiguration {
  List<String> targetUrls(TestRunId run, String accountId);

  @Nullable String signingSecret(TestRunId run, String accountId);
}
