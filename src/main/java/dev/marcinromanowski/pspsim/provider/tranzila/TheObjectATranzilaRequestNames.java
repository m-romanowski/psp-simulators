package dev.marcinromanowski.pspsim.provider.tranzila;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Optional;

final class TheObjectATranzilaRequestNames {

  private TheObjectATranzilaRequestNames() {}

  static List<TranzilaTerminal> theTerminalsNamed(
      TranzilaTerminals terminals, String terminalName) {
    if (!ANulCharacter.isAbsentFrom(terminalName)) {
      return List.of();
    }
    return terminals.named(terminalName);
  }

  static Optional<TranzilaChallenge> theChallenge(TranzilaChallenges challenges, String trackId) {
    if (!ANulCharacter.isAbsentFrom(trackId)) {
      return Optional.empty();
    }
    return challenges.find(trackId);
  }

  static Optional<TranzilaHandshake> theHandshake(
      TranzilaHandshakes handshakes, TestRunId testRunId, String thtk) {
    if (!ANulCharacter.isAbsentFrom(thtk)) {
      return Optional.empty();
    }
    return handshakes.find(testRunId, thtk);
  }
}
