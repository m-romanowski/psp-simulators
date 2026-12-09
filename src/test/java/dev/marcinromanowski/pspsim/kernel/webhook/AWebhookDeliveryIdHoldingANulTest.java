package dev.marcinromanowski.pspsim.kernel.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.DeliveryShaping;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.OutsideAnyUnitOfWork;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AWebhookDeliveryIdHoldingANulTest {

  private static final ProviderId PROVIDER = ProviderId.of("aprovider");

  private static final TestRunId RUN = TestRunId.of("a-delivery-id-holding-a-nul");

  private final List<String> asked = new ArrayList<>();

  private final WebhookDispatcher dispatcher =
      new WebhookDispatcher(
          answeringNothing(WebhookDeliveries.class),
          answeringNothing(MerchantEndpoint.class),
          answeringNothing(AuditTrail.class),
          answeringNothing(SimulatorClock.class),
          answeringNothing(IdGenerator.class),
          new RetryPlan(List.of(Duration.ZERO)),
          new DeliveryShaping(new InMemoryScenarioRules()),
          List.of(),
          List.of(),
          OutsideAnyUnitOfWork.RUNS_AT_ONCE);

  @Test
  void a_delivery_id_holding_a_nul_finds_no_delivery_and_no_store_is_asked() {
    String nul = String.valueOf((char) 0);

    for (String deliveryId : List.of(nul, "whd" + nul + "_1", "whd_1" + nul)) {
      assertThat(dispatcher.find(PROVIDER, RUN, deliveryId)).isEmpty();
      assertThat(dispatcher.retry(PROVIDER, RUN, deliveryId)).isEmpty();
      assertThat(dispatcher.retry(PROVIDER, RUN, deliveryId, "http://merchant.example/hook"))
          .isEmpty();
    }
    assertThat(asked).isEmpty();
  }

  private <T> T answeringNothing(Class<T> type) {
    return type.cast(
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (proxy, method, arguments) -> {
              asked.add(type.getSimpleName() + "." + method.getName());
              throw new AssertionError(type.getSimpleName() + "." + method.getName());
            }));
  }
}
