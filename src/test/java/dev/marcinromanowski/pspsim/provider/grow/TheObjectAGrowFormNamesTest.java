package dev.marcinromanowski.pspsim.provider.grow;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.money.Amount;
import dev.marcinromanowski.pspsim.kernel.money.Ledger;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TheObjectAGrowFormNamesTest {

  private static final String NUL = String.valueOf((char) 0);

  private static final TestRunId RUN = TestRunId.of("grow-object-a-form-names");

  private static final Instant NOW = Instant.parse("2026-09-07T12:00:00Z");

  private static final GrowTransaction HELD =
      new GrowTransaction(
          RUN,
          GrowTransactionKind.PAYMENT,
          "800001",
          "token",
          "merchant-1",
          "100001",
          null,
          "89474280",
          "07/09/26",
          "A payment",
          "Israel Israeli",
          "0505503144",
          null,
          GrowRecordedCard.THE_PUBLISHED_SANDBOX_CARD,
          Amount.of("120.50"),
          Ledger.empty(),
          ObjectOrigin.PROVIDER_API,
          NOW,
          NOW);

  private static final GrowPaymentProcess PROCESS = GrowAuditFixtures.process(RUN, "100001");

  private final List<String> asked = new ArrayList<>();

  private final GrowTransactions transactions =
      (GrowTransactions)
          Proxy.newProxyInstance(
              GrowTransactions.class.getClassLoader(),
              new Class<?>[] {GrowTransactions.class},
              (proxy, method, arguments) -> {
                asked.add(method.getName());
                return Optional.of(HELD);
              });

  private final GrowPaymentProcesses processes =
      (GrowPaymentProcesses)
          Proxy.newProxyInstance(
              GrowPaymentProcesses.class.getClassLoader(),
              new Class<?>[] {GrowPaymentProcesses.class},
              (proxy, method, arguments) -> {
                asked.add(method.getName());
                return Optional.of(PROCESS);
              });

  @Test
  void an_id_or_a_token_holding_a_nul_names_no_object_and_asks_no_store() {
    for (List<String> pair :
        List.of(
            List.of(NUL, "token"),
            List.of("800001" + NUL, "token"),
            List.of("800001", NUL + "token"),
            List.of("800001", "token" + NUL))) {
      String id = pair.get(0);
      String token = pair.get(1);
      assertThat(TheObjectAGrowFormNames.theTransaction(transactions, RUN, "merchant-1", id, token))
          .as(pair.toString())
          .isEmpty();
      assertThat(TheObjectAGrowFormNames.theProcess(processes, RUN, id, token))
          .as(pair.toString())
          .isEmpty();
      assertThat(
              TheObjectAGrowFormNames.theProcessOfTheTransaction(
                  processes, RUN, "merchant-1", id, token))
          .as(pair.toString())
          .isEmpty();
    }
    assertThat(asked).isEmpty();
  }

  @Test
  void an_id_and_a_token_holding_no_nul_are_answered_by_the_store() {
    assertThat(
            TheObjectAGrowFormNames.theTransaction(
                transactions, RUN, "merchant-1", "800001", "token"))
        .contains(HELD);
    assertThat(TheObjectAGrowFormNames.theProcess(processes, RUN, "100001", "token"))
        .contains(PROCESS);
    assertThat(
            TheObjectAGrowFormNames.theProcessOfTheTransaction(
                processes, RUN, "merchant-1", "800001", "token"))
        .contains(PROCESS);
    assertThat(asked).containsExactly("find", "find", "findByTransaction");
  }
}
