package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TheSessionATransactionalTokenNamesTest {

  private static final String NUL = String.valueOf((char) 0);

  private static final TestRunId RUN = TestRunId.of("autra-transactional-token");

  @Test
  void a_token_holding_a_nul_names_no_session_and_asks_no_store() {
    List<String> asked = new ArrayList<>();
    AutraSessions sessions =
        (AutraSessions)
            Proxy.newProxyInstance(
                AutraSessions.class.getClassLoader(),
                new Class<?>[] {AutraSessions.class},
                (proxy, method, arguments) -> {
                  asked.add(method.getName());
                  return Optional.empty();
                });

    for (String token : List.of(NUL, "token" + NUL, NUL + "token")) {
      assertThat(TheSessionATransactionalTokenNames.find(sessions, RUN, token)).isEmpty();
    }
    assertThat(asked).isEmpty();
  }

  @Test
  void a_token_holding_no_nul_names_the_session_the_store_opened_under_it() {
    AutraDoubles.Sessions sessions = new AutraDoubles.Sessions();
    AutraSession opened =
        new AutraSession(
            RUN, "token", "merchant-1", "25055662000190", Instant.parse("2026-09-22T10:00:00Z"));
    sessions.open(opened);

    assertThat(TheSessionATransactionalTokenNames.find(sessions, RUN, "token")).contains(opened);
    assertThat(TheSessionATransactionalTokenNames.find(sessions, RUN, "another")).isEmpty();
  }
}
