package dev.marcinromanowski.pspsim.provider.grow;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

final class GrowSavedCardToken {

  private GrowSavedCardToken() {}

  static Optional<GrowPaymentProcess> theProcessThatSavedIt(
      GrowPaymentProcesses processes, TestRunId testRunId, String merchantId, String cardToken) {
    if (!ANulCharacter.isAbsentFrom(cardToken)) {
      return Optional.empty();
    }
    return processes.findByCardToken(testRunId, merchantId, cardToken);
  }
}
