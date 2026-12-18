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
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PixBankingScenariosTest {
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
  private final PixBankingScenarios scenarios =
      new PixBankingScenarios(
          engine,
          new InMemoryKeyedExchanges()
              .logOf(
                  new ProviderKeyMechanisms(
                      ProviderId.of("autra"),
                      AutraPixBanking.keys(),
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
        .thenReturn(new ScenarioDecision.Pend("pending", Duration.ofSeconds(1), null, null));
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

  @Test
  void a_reversal_is_decided_on_its_own_operation_and_on_a_flow_apart_from_a_charge_of_that_key() {
    scenarios.decide(
        CALL,
        CONTEXT,
        "bank",
        "key",
        BigDecimal.ONE,
        null,
        PixBankingDeclarations.CREATE,
        () -> ANSWER);
    scenarios.reverse(
        CALL, CONTEXT, "bank", "key", new BigDecimal("5.50"), () -> ANSWER, landing -> ANSWER);
    scenarios.reverse(
        CALL, CONTEXT, "bank", "key", BigDecimal.TEN, () -> ANSWER, landing -> ANSWER);
    scenarios.reverse(
        CALL, CONTEXT, "bank", "other-key", BigDecimal.TEN, () -> ANSWER, landing -> ANSWER);
    var reversal = requests.get(1);
    assertThat(reversal.operation()).isEqualTo("POST /v1/banking/pix/reversals");
    assertThat(reversal.storyKey()).startsWith("pix-banking-reversal:");
    assertThat(requests.getFirst().storyKey()).startsWith("pix-banking-charge:");
    assertThat(reversal.storyKey()).isNotEqualTo(requests.getFirst().storyKey());
    assertThat(requests.get(2).storyKey()).isEqualTo(reversal.storyKey());
    assertThat(requests.get(3).storyKey()).isNotEqualTo(reversal.storyKey());
    assertThat(reversal.merchantId()).isEqualTo("owner");
    assertThat(reversal.providerObjectId()).isNull();
    assertThat(reversal.amount().number()).contains(new BigDecimal("5.50"));
    assertThat(reversal.currency()).isEqualTo("BRL");
    assertThat(reversal.headers()).isEqualTo(CALL.headers());
  }

  @Test
  void each_reversal_decision_hands_the_operation_its_landing_and_names_the_rule() {
    List<PixReversalLanding> landings = new ArrayList<>();
    Function<PixReversalLanding, AutraOperationResult> action =
        landing -> {
          landings.add(landing);
          return ANSWER;
        };
    assertThat(
            scenarios
                .reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action)
                .scenarioId())
        .isNull();
    when(engine.decide(any())).thenReturn(new ScenarioDecision.Proceed("success"));
    assertThat(
            scenarios
                .reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action)
                .scenarioId())
        .isEqualTo("success");
    when(engine.decide(any())).thenReturn(new ScenarioDecision.Fail("rejecting", "AM04"));
    assertThat(
            scenarios
                .reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action)
                .scenarioId())
        .isEqualTo("rejecting");
    when(engine.decide(any()))
        .thenReturn(new ScenarioDecision.Pend("settling", Duration.ofSeconds(3), null, null));
    assertThat(
            scenarios
                .reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action)
                .scenarioId())
        .isEqualTo("settling");
    when(engine.decide(any()))
        .thenReturn(new ScenarioDecision.Pend("failing", Duration.ofSeconds(4), "AM05", null));
    assertThat(
            scenarios
                .reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action)
                .scenarioId())
        .isEqualTo("failing");
    var fault = new TransportFault.ServerError(502);
    when(engine.decide(any())).thenReturn(new ScenarioDecision.Disrupt("lost", fault));
    var disrupted =
        scenarios.reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action);
    assertThat(disrupted.scenarioId()).isEqualTo("lost");
    assertThat(disrupted.fault()).isEqualTo(fault);
    assertThat(disrupted.body()).isEqualTo(ANSWER.body());
    assertThat(landings)
        .containsExactly(
            new PixReversalLanding(
                Duration.ZERO,
                PixReversalStatus.COMPLETED,
                PixReversalStatus.ACCEPTED,
                null,
                false),
            new PixReversalLanding(
                Duration.ZERO, PixReversalStatus.COMPLETED, PixReversalStatus.ACCEPTED, null, true),
            new PixReversalLanding(
                Duration.ZERO,
                PixReversalStatus.REJECTED,
                PixReversalStatus.ACCEPTED,
                "AM04",
                false),
            new PixReversalLanding(
                Duration.ofSeconds(3),
                PixReversalStatus.COMPLETED,
                PixReversalStatus.ACCEPTED,
                null,
                false),
            new PixReversalLanding(
                Duration.ofSeconds(4),
                PixReversalStatus.FAILED,
                PixReversalStatus.ACCEPTED,
                "AM05",
                false),
            new PixReversalLanding(
                Duration.ZERO,
                PixReversalStatus.COMPLETED,
                PixReversalStatus.ACCEPTED,
                null,
                false));
    when(engine.decide(any()))
        .thenReturn(
            new ScenarioDecision.Preempt(
                "preempt",
                ((TransportFault.WithoutTheOperation.Answered) fault.answeredWithoutTheOperation())
                    .delivery()));
    var preempted =
        scenarios.reverse(CALL, CONTEXT, "bank", "key", BigDecimal.ONE, () -> ANSWER, action);
    assertThat(preempted.scenarioId()).isEqualTo("preempt");
    assertThat(preempted.insteadOfTheOperation().httpStatus()).isEqualTo(502);
    assertThat(landings).hasSize(6);
  }

  @Test
  void a_faulted_settling_reversal_lands_completed_reads_failed_until_then_and_answers_the_fault() {
    List<PixReversalLanding> landings = new ArrayList<>();
    var fault = new TransportFault.ServerError(503);
    when(engine.decide(any()))
        .thenReturn(new ScenarioDecision.Pend("unconfirmed", Duration.ofSeconds(30), null, fault));

    var answered =
        scenarios.reverse(
            CALL,
            CONTEXT,
            "bank",
            "key",
            BigDecimal.ONE,
            () -> ANSWER,
            landing -> {
              landings.add(landing);
              return ANSWER;
            });

    assertThat(answered.scenarioId()).isEqualTo("unconfirmed");
    assertThat(answered.fault()).isEqualTo(fault);
    assertThat(answered.body()).isEqualTo(ANSWER.body());
    assertThat(landings)
        .containsExactly(
            new PixReversalLanding(
                Duration.ofSeconds(30),
                PixReversalStatus.COMPLETED,
                PixReversalStatus.FAILED,
                null,
                false));
  }

  @Test
  void a_faulted_settling_reversal_naming_a_code_reads_failed_lands_failed_and_answers_the_fault() {
    List<PixReversalLanding> landings = new ArrayList<>();
    var fault = new TransportFault.ServerError(503);
    when(engine.decide(any()))
        .thenReturn(new ScenarioDecision.Pend("declining", Duration.ofSeconds(30), "AM04", fault));

    var answered =
        scenarios.reverse(
            CALL,
            CONTEXT,
            "bank",
            "key",
            BigDecimal.ONE,
            () -> ANSWER,
            landing -> {
              landings.add(landing);
              return ANSWER;
            });

    assertThat(answered.scenarioId()).isEqualTo("declining");
    assertThat(answered.fault()).isEqualTo(fault);
    assertThat(answered.body()).isEqualTo(ANSWER.body());
    assertThat(landings)
        .containsExactly(
            new PixReversalLanding(
                Duration.ofSeconds(30),
                PixReversalStatus.FAILED,
                PixReversalStatus.FAILED,
                "AM04",
                false));
  }
}
