package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.idempotency.InMemoryKeyedExchanges;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioDecision;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRequest;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderKeyMechanisms;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PixChargeScenariosTest {
  private static final TestRunId RUN = TestRunId.of("banking-scenarios");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.PROVIDER_API);
  private static final AutraApiCall CALL =
      AutraApiCall.of(
          "POST",
          AutraPixBanking.IMMEDIATE_PATH,
          Map.of(),
          Map.of("X-Test-Case", List.of("fault")),
          "{}");
  private static final AutraOperationResult ANSWER =
      AutraOperationResult.succeeded("canonical", AutraBody.of(200, AutraJson.object(Map.of())));
  private final ScenarioEngine engine = mock(ScenarioEngine.class);
  private final List<ScenarioRequest> requests = new ArrayList<>();
  private final PixChargeScenarios scenarios =
      new PixChargeScenarios(
          engine,
          new InMemoryKeyedExchanges()
              .logOf(
                  new ProviderKeyMechanisms(
                      ProviderId.of("autra"),
                      List.of(AutraPixBanking.idempotencyKey()),
                      Map.of(
                          KeyRole.DUPLICATE_DETECTION_KEY,
                          "No duplicate detection on charge.",
                          KeyRole.CORRELATION_KEY,
                          "No correlation key on charge."),
                      answer -> answer)));

  @BeforeEach
  void recordRequests() {
    when(engine.decide(any()))
        .thenAnswer(
            call -> {
              requests.add(call.getArgument(0));
              return new ScenarioDecision.NoScenario();
            });
  }

  @Test
  void the_story_key_is_stable_across_post_get_and_amount_spellings_but_scoped_to_the_identity() {
    scenarios.decide(
        CALL,
        CONTEXT,
        "bank",
        "key",
        new BigDecimal("20"),
        null,
        PixBankingDeclarations.CREATE,
        () -> ANSWER);
    scenarios.decide(
        CALL,
        CONTEXT,
        "bank",
        "key",
        new BigDecimal("20.00"),
        "canonical",
        PixBankingDeclarations.GET,
        () -> ANSWER);
    assertThat(requests.get(0).storyKey()).isEqualTo(requests.get(1).storyKey());
    var get = requests.get(1);
    assertThat(get.provider()).isEqualTo(ProviderId.of("autra"));
    assertThat(get.testRunId()).isEqualTo(RUN);
    assertThat(get.merchantId()).isEqualTo("owner");
    assertThat(get.orderId()).isNull();
    assertThat(get.customerId()).isNull();
    assertThat(get.paymentMethodId()).isNull();
    assertThat(get.providerObjectId()).isEqualTo("canonical");
    assertThat(get.amount().number()).contains(new BigDecimal("20.00"));
    assertThat(get.currency()).isEqualTo("BRL");
    assertThat(get.operation()).isEqualTo(PixBankingDeclarations.GET);
    assertThat(get.headers()).isEqualTo(CALL.headers());
    assertThat(requests.get(0).providerObjectId()).isNull();
    scenarios.decide(
        CALL,
        CONTEXT,
        "other-bank",
        "key",
        BigDecimal.ONE,
        null,
        PixBankingDeclarations.CREATE,
        () -> ANSWER);
    scenarios.decide(
        CALL,
        CONTEXT,
        "bank",
        "other-key",
        BigDecimal.ONE,
        null,
        PixBankingDeclarations.CREATE,
        () -> ANSWER);
    scenarios.decide(
        CALL,
        new AutraCallContext(RUN, "other-owner", NOW, ObjectOrigin.PROVIDER_API),
        "bank",
        "key",
        BigDecimal.ONE,
        null,
        PixBankingDeclarations.CREATE,
        () -> ANSWER);
    assertThat(requests.subList(1, requests.size()))
        .extracting(ScenarioRequest::storyKey)
        .doesNotHaveDuplicates();
    scenarios.decide(
        CALL,
        new AutraCallContext(RUN, "ą".repeat(128), NOW, ObjectOrigin.PROVIDER_API),
        "bank",
        "key",
        BigDecimal.ONE,
        null,
        PixBankingDeclarations.CREATE,
        () -> ANSWER);
    assertThat(requests.getLast().storyKey()).hasSizeLessThan(512);
  }

  @Test
  void a_preemption_leaves_the_action_untouched_and_a_disruption_runs_it_once() {
    var executions = new AtomicInteger();
    var fault = new TransportFault.ServerError(502);
    when(engine.decide(any()))
        .thenReturn(
            new ScenarioDecision.Preempt(
                "preempt",
                ((TransportFault.WithoutTheOperation.Answered) fault.answeredWithoutTheOperation())
                    .delivery()));
    var preempted =
        scenarios.decide(
            CALL,
            CONTEXT,
            "bank",
            "key",
            BigDecimal.ONE,
            null,
            PixBankingDeclarations.CREATE,
            () -> {
              executions.incrementAndGet();
              return ANSWER;
            });
    assertThat(executions).hasValue(0);
    assertThat(preempted.scenarioId()).isEqualTo("preempt");
    assertThat(preempted.insteadOfTheOperation().httpStatus()).isEqualTo(502);
    when(engine.decide(any())).thenReturn(new ScenarioDecision.Disrupt("lost", fault));
    var disrupted =
        scenarios.decide(
            CALL,
            CONTEXT,
            "bank",
            "key",
            BigDecimal.ONE,
            null,
            PixBankingDeclarations.CREATE,
            () -> {
              executions.incrementAndGet();
              return ANSWER;
            });
    assertThat(executions).hasValue(1);
    assertThat(disrupted.scenarioId()).isEqualTo("lost");
    assertThat(disrupted.fault()).isEqualTo(fault);
    assertThat(disrupted.body()).isEqualTo(ANSWER.body());
    when(engine.decide(any())).thenReturn(new ScenarioDecision.Proceed("success"));
    assertThat(
            scenarios
                .decide(
                    CALL,
                    CONTEXT,
                    "bank",
                    "key",
                    BigDecimal.ONE,
                    null,
                    PixBankingDeclarations.CREATE,
                    () -> ANSWER)
                .scenarioId())
        .isEqualTo("success");
  }

  @Test
  void decisions_outside_the_declared_contract_are_rejected() {
    when(engine.decide(any())).thenReturn(new ScenarioDecision.Fail("fail", "AUTHORIZER_REJECTED"));
    assertThatThrownBy(
            () ->
                scenarios.decide(
                    CALL,
                    CONTEXT,
                    "bank",
                    "key",
                    BigDecimal.ONE,
                    null,
                    PixBankingDeclarations.CREATE,
                    () -> ANSWER))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("AUTHORIZER_REJECTED");
    when(engine.decide(any()))
        .thenReturn(new ScenarioDecision.Pend("pending", Duration.ofSeconds(1), null));
    assertThatThrownBy(
            () ->
                scenarios.decide(
                    CALL,
                    CONTEXT,
                    "bank",
                    "key",
                    BigDecimal.ONE,
                    null,
                    PixBankingDeclarations.CREATE,
                    () -> ANSWER))
        .isInstanceOf(IllegalStateException.class);
  }
}
