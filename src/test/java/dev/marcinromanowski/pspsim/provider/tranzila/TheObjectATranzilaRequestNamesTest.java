package dev.marcinromanowski.pspsim.provider.tranzila;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TheObjectATranzilaRequestNamesTest {

  private static final String NUL = String.valueOf((char) 0);

  private static final TestRunId RUN = TestRunId.of("tranzila-object-a-request-names");

  private static final TranzilaTerminal TERMINAL =
      TranzilaDoubles.terminal(RUN, "account-1", "myterminal");

  private static final TranzilaHandshake HANDSHAKE =
      new TranzilaHandshake(
          "thtk-1",
          RUN,
          "account-1",
          "myterminal",
          "25",
          null,
          Instant.parse("2026-10-14T09:00:00Z"),
          Instant.parse("2026-10-14T09:20:00Z"));

  private final List<String> asked = new ArrayList<>();

  private final TranzilaTerminals terminals =
      (TranzilaTerminals)
          Proxy.newProxyInstance(
              TranzilaTerminals.class.getClassLoader(),
              new Class<?>[] {TranzilaTerminals.class},
              (proxy, method, arguments) -> {
                asked.add("terminals." + method.getName());
                return List.of(TERMINAL);
              });

  private final TranzilaChallenges challenges =
      (TranzilaChallenges)
          Proxy.newProxyInstance(
              TranzilaChallenges.class.getClassLoader(),
              new Class<?>[] {TranzilaChallenges.class},
              (proxy, method, arguments) -> {
                asked.add("challenges." + method.getName());
                return Optional.empty();
              });

  private final TranzilaHandshakes handshakes =
      (TranzilaHandshakes)
          Proxy.newProxyInstance(
              TranzilaHandshakes.class.getClassLoader(),
              new Class<?>[] {TranzilaHandshakes.class},
              (proxy, method, arguments) -> {
                asked.add("handshakes." + method.getName());
                return Optional.of(HANDSHAKE);
              });

  @Test
  void a_value_holding_a_nul_names_nothing_and_asks_no_store() {
    for (String held : List.of(NUL, "my" + NUL + "terminal", "myterminal" + NUL)) {
      assertThat(TheObjectATranzilaRequestNames.theTerminalsNamed(terminals, held)).isEmpty();
      assertThat(TheObjectATranzilaRequestNames.theChallenge(challenges, held)).isEmpty();
      assertThat(TheObjectATranzilaRequestNames.theHandshake(handshakes, RUN, held)).isEmpty();
    }
    assertThat(asked).isEmpty();
  }

  @Test
  void a_value_holding_no_nul_is_answered_by_the_store() {
    assertThat(TheObjectATranzilaRequestNames.theTerminalsNamed(terminals, "myterminal"))
        .containsExactly(TERMINAL);
    assertThat(TheObjectATranzilaRequestNames.theChallenge(challenges, "track-1")).isEmpty();
    assertThat(TheObjectATranzilaRequestNames.theHandshake(handshakes, RUN, "thtk-1"))
        .contains(HANDSHAKE);
    assertThat(asked).containsExactly("terminals.named", "challenges.find", "handshakes.find");
  }
}
