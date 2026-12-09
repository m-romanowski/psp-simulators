package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;

public interface PixCheckoutCallbackConfiguration {
  List<String> targetUrls(TestRunId run, String accountId);
}
