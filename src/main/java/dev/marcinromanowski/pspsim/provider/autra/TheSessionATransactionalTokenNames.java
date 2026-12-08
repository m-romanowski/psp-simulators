package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

final class TheSessionATransactionalTokenNames {

  private TheSessionATransactionalTokenNames() {}

  static Optional<AutraSession> find(
      AutraSessions sessions, TestRunId testRunId, String transactionalToken) {
    if (!ANulCharacter.isAbsentFrom(transactionalToken)) {
      return Optional.empty();
    }
    return sessions.session(testRunId, transactionalToken);
  }
}
