package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.fault.FaultPlacement;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFaultKind;
import dev.marcinromanowski.pspsim.kernel.idempotency.ExchangeVerdict;
import dev.marcinromanowski.pspsim.kernel.idempotency.FingerprintedRequest;
import dev.marcinromanowski.pspsim.kernel.idempotency.InMemoryKeyedExchanges;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchange;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangeQuery;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedRequest;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioDecision;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRequest;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderKeyMechanisms;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class CreatePixReversalTest {
  private static final TestRunId RUN = TestRunId.of("reversal-create-unit");
  private static final Instant PAID = Instant.parse("2026-12-04T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:05.123456789Z");
  private static final Instant STORED = Instant.parse("2026-12-04T10:00:05.123456Z");
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.UI);
  private static final PixBankingAccounts.Account ACCOUNT =
      new PixBankingAccounts.Account("bank", "tenant", "12345678000190", "owner-0001", Set.of());
  private static final PixBankingAccounts.Account CORRELATING =
      new PixBankingAccounts.Account(
          "bank",
          "tenant",
          "12345678000190",
          "owner-1",
          Set.of(AutraIncubatingFeature.REVERSAL_CORRELATION));
  private static final AutraJson.JsonObject PAYER =
      AutraJson.object(Map.of("name", AutraJson.text("Payer Name")));
  private static final PixChargeAddress ORIGINAL = new PixChargeAddress("owner", "bank", "charge");
  private static final PixCharge PAID_CHARGE =
      new PixCharge(
          RUN,
          ORIGINAL,
          "TXIDTXIDTXIDTXIDTXIDTXIDTX",
          "pix-key",
          new BigDecimal("20.00"),
          60,
          PAID,
          PAID.plusSeconds(60),
          "qr",
          "fp",
          "{}",
          ObjectOrigin.PROVIDER_API,
          new PixReceipt("E2E", PAID, "event", "tenant", PAYER, ObjectOrigin.UI),
          List.of());
  private static final String BY_KEY =
      "{\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"amount\":5.50,\"reason\":\"REFUND\",\"description\":\"d\",\"idempotencyKey\":\"key-1\"}";
  private final PixReversals reversals = mock(PixReversals.class);
  private final PixCharges charges = mock(PixCharges.class);
  private final PixReceipts receipts = mock(PixReceipts.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final InMemoryKeyedExchanges history = new InMemoryKeyedExchanges();
  private final ProviderKeyMechanisms mechanisms =
      new ProviderKeyMechanisms(
          ProviderId.of("autra"),
          AutraPixBanking.keys(),
          Map.of(
              KeyRole.DUPLICATE_DETECTION_KEY,
              "No duplicate check on reversal.",
              KeyRole.CORRELATION_KEY,
              "No correlation key on reversal."),
          answer -> answer);
  private final KeyedExchangeLog log = history.logOf(mechanisms);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final WebhookDispatcher dispatcher = mock(WebhookDispatcher.class);
  private final ScenarioEngine engine = mock(ScenarioEngine.class);
  private final List<ScenarioRequest> decided = new ArrayList<>();
  private final CreatePixReversal create =
      new CreatePixReversal(
          reversals,
          charges,
          receipts,
          new PixBankingBalances(receipts, reversals),
          log,
          ids,
          new PixReversalWebhooks(reversals, new PixWebhookQueue(subscriptions, dispatcher)),
          new PixBankingScenarios(engine, log));

  @BeforeEach
  void paidOriginal() {
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(Optional.of(PAID_CHARGE));
    when(charges.paidWith(RUN, "owner", "bank", "E2E")).thenReturn(Optional.of(PAID_CHARGE));
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("20.00"));
    when(receipts.debit(any(), anyString(), anyString(), any())).thenReturn(1);
    when(ids.hex(32))
        .thenReturn("00112233445566778899aabbccddeeff", "ffeeddccbbaa99887766554433221100");
    when(ids.hex(20)).thenReturn("abcdef1234567890abcd");
    when(ids.hex(11)).thenReturn("abcdef12345");
    when(reversals.insert(any())).thenReturn(true);
    decidedAs(new ScenarioDecision.NoScenario());
  }

  private void decidedAs(ScenarioDecision decision) {
    doAnswer(
            asked -> {
              decided.add(asked.getArgument(0));
              return decision;
            })
        .when(engine)
        .decide(any());
  }

  private PixReversal stored() {
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    return captured.getValue();
  }

  private KeyedExchange onlyExchange() {
    return history
        .exchanges(mechanisms, new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10))
        .exchanges()
        .getFirst();
  }

  @Test
  void the_decision_is_asked_about_the_reversal_post_its_amount_and_its_business_key_flow() {
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    create.handle(
        call(BY_KEY.replace("key-1", "key-2")),
        new PixBankingAccounts.Account("bank", "t", "12345678000190", "owner-0001", Set.of()),
        CONTEXT);
    assertThat(decided).hasSize(2);
    var asked = decided.getFirst();
    assertThat(asked.provider()).isEqualTo(ProviderId.of("autra"));
    assertThat(asked.testRunId()).isEqualTo(RUN);
    assertThat(asked.merchantId()).isEqualTo("owner");
    assertThat(asked.providerObjectId()).isNull();
    assertThat(asked.operation()).isEqualTo("POST /v1/banking/pix/reversals");
    assertThat(asked.amount().number()).contains(new BigDecimal("5.50"));
    assertThat(asked.currency()).isEqualTo("BRL");
    assertThat(asked.storyKey()).startsWith("pix-banking-reversal:");
    assertThat(decided.getLast().storyKey()).isNotEqualTo(asked.storyKey());
  }

  @Test
  void a_pending_decision_accepts_now_and_lands_completed_once_it_settles() {
    when(subscriptions.find(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub",
                    "tenant",
                    "https://merchant.example/callback",
                    List.of("*"),
                    true,
                    PAID,
                    PAID)));
    when(dispatcher.schedule(any())).thenReturn(List.of());
    decidedAs(new ScenarioDecision.Pend("pending", Duration.ofSeconds(30), null, null));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.createdAt()).isEqualTo(STORED);
    assertThat(stored.landsAt()).isEqualTo(STORED.plusSeconds(30));
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(stored.readsBeforeLanding()).isEqualTo(PixReversalStatus.ACCEPTED);
    assertThat(stored.lastError()).isNull();
    assertThat(result.scenarioId()).isEqualTo("pending");
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields()).containsEntry("status", List.of("ACCEPTED"));
    verify(receipts).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
    var event = ArgumentCaptor.forClass(PixReversalCompletedEvent.class);
    verify(reversals).record(eq(RUN), eq(stored.address()), event.capture());
    assertThat(event.getValue().occurredAt()).isEqualTo(STORED.plusSeconds(30));
    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().delay()).isEqualTo(Duration.ofSeconds(30));
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(ExchangeVerdict.FIRST_REQUEST);
  }

  @Test
  void a_faulted_pending_decision_debits_now_reads_failed_until_it_lands_and_records_its_event() {
    when(subscriptions.find(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub",
                    "tenant",
                    "https://merchant.example/callback",
                    List.of("*"),
                    true,
                    PAID,
                    PAID)));
    when(dispatcher.schedule(any())).thenReturn(List.of());
    var fault = new TransportFault.ServerError(503);
    decidedAs(new ScenarioDecision.Pend("unconfirmed", Duration.ofSeconds(30), null, fault));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.landsAt()).isEqualTo(STORED.plusSeconds(30));
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(stored.readsBeforeLanding()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.lastError()).isNull();
    assertThat(stored.answeredCompleted()).isFalse();
    assertThat(stored.released()).isFalse();
    assertThat(result.scenarioId()).isEqualTo("unconfirmed");
    assertThat(result.fault()).isEqualTo(fault);
    assertThat(result.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\",\"description\":\"d\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\"}");
    assertThat(AutraJsonWriter.toText(stored.jsonAt(STORED)))
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\",\"description\":\"d\","
                + "\"lastError\":\"The outcome of this reversal is not confirmed yet.\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\","
                + "\"failedAt\":\"2026-12-04T10:00:05.123456Z\"}");
    verify(receipts).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
    var event = ArgumentCaptor.forClass(PixReversalCompletedEvent.class);
    verify(reversals).record(eq(RUN), eq(stored.address()), event.capture());
    assertThat(event.getValue().occurredAt()).isEqualTo(STORED.plusSeconds(30));
    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().delay()).isEqualTo(Duration.ofSeconds(30));
    assertThat(onlyExchange().requests())
        .singleElement()
        .satisfies(
            attempt -> {
              assertThat(attempt.transportFault().kind())
                  .isEqualTo(TransportFaultKind.SERVER_ERROR);
              assertThat(attempt.transportFault().placement())
                  .isEqualTo(FaultPlacement.AFTER_THE_OPERATION);
            });
  }

  @Test
  void a_pending_decision_naming_a_code_lands_failed_with_it_and_records_no_event() {
    decidedAs(new ScenarioDecision.Pend("pending", Duration.ofSeconds(30), "AM04", null));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.landsAt()).isEqualTo(STORED.plusSeconds(30));
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.lastError()).isEqualTo("AM04");
    assertThat(result.scenarioId()).isEqualTo("pending");
    assertThat(result.body().fields()).containsEntry("status", List.of("ACCEPTED"));
    assertThat(result.body().text()).doesNotContain("lastError");
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(subscriptions, dispatcher);
  }

  @Test
  void a_faulted_pending_decision_naming_a_code_debits_nothing_and_records_no_event() {
    var fault = new TransportFault.ServerError(503);
    decidedAs(new ScenarioDecision.Pend("declining", Duration.ofSeconds(30), "AM04", fault));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.landsAt()).isEqualTo(STORED.plusSeconds(30));
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.readsBeforeLanding()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.lastError()).isEqualTo("AM04");
    assertThat(stored.answeredCompleted()).isFalse();
    assertThat(stored.released()).isFalse();
    assertThat(result.scenarioId()).isEqualTo("declining");
    assertThat(result.fault()).isEqualTo(fault);
    assertThat(result.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\",\"description\":\"d\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\"}");
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(subscriptions, dispatcher);
  }

  @Test
  void the_submission_refusal_code_fails_with_422_and_records_the_failed_released_object() {
    decidedAs(new ScenarioDecision.Fail("submission-refusal", "REVERSAL_REJECTED"));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal held = stored();
    assertThat(result.body().httpStatus()).isEqualTo(422);
    assertThat(result.outcome()).isEqualTo(ProviderOutcome.FAILURE);
    assertThat(result.scenarioId()).isEqualTo("submission-refusal");
    assertThat(result.refusal().theObjectItNames()).contains(held.address().encoded());
    assertThat(result.fault()).isNull();
    assertThat(held.landsAs()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(held.landsAt()).isEqualTo(STORED);
    assertThat(held.released()).isTrue();
    assertThat(held.holdsTheOriginalAt(PAID)).isFalse();
    assertThat(held.heldFromTheBalanceAt(PAID)).isFalse();
    assertThat(held.lastError()).isEqualTo("The reversal was rejected at submission.");
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(dispatcher, subscriptions);
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(ExchangeVerdict.FIRST_REQUEST);

    when(reversals.underKey(RUN, "owner", "bank", "key-1")).thenReturn(Optional.of(held));
    var replay = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    assertThat(replay.body().httpStatus()).isEqualTo(200);
    assertThat(replay.body().fields()).containsEntry("status", List.of("FAILED"));
    assertThat(replay.scenarioId()).isEqualTo("submission-refusal");
    verify(reversals, times(1)).insert(any());
  }

  @Test
  void a_terminal_failure_accepts_and_lands_rejected_at_acceptance_without_an_event() {
    decidedAs(new ScenarioDecision.Fail("rejecting", "BACEN_UNAVAILABLE"));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.landsAt()).isEqualTo(STORED);
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.REJECTED);
    assertThat(stored.lastError()).isEqualTo("BACEN_UNAVAILABLE");
    assertThat(result.scenarioId()).isEqualTo("rejecting");
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields()).containsEntry("status", List.of("ACCEPTED"));
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(subscriptions, dispatcher);
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::stateChanged)
        .containsExactly(true);
  }

  @Test
  void an_answer_instead_of_the_operation_stores_debits_and_records_nothing() {
    var fault = new TransportFault.ServerError(503);
    decidedAs(
        new ScenarioDecision.Preempt(
            "instead",
            ((TransportFault.WithoutTheOperation.Answered) fault.answeredWithoutTheOperation())
                .delivery()));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    assertThat(result.scenarioId()).isEqualTo("instead");
    assertThat(result.insteadOfTheOperation().httpStatus()).isEqualTo(503);
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    assertThat(history.recorded()).isEmpty();
  }

  @Test
  void a_fault_after_the_operation_keeps_the_reversal_and_records_the_fault_under_its_key() {
    var fault = new TransportFault.ServerError(502);
    decidedAs(new ScenarioDecision.Disrupt("lost", fault));

    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(stored.landsAt()).isEqualTo(STORED);
    assertThat(result.scenarioId()).isEqualTo("lost");
    assertThat(result.fault()).isEqualTo(fault);
    verify(receipts).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
    assertThat(onlyExchange().requests())
        .singleElement()
        .satisfies(
            attempt -> {
              assertThat(attempt.transportFault().kind())
                  .isEqualTo(TransportFaultKind.SERVER_ERROR);
              assertThat(attempt.transportFault().placement())
                  .isEqualTo(FaultPlacement.AFTER_THE_OPERATION);
            });
  }

  @Test
  void
      a_replay_passes_through_the_decision_and_answers_the_current_state_under_the_deciding_rule() {
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    PixReversal held = stored();
    when(reversals.underKey(RUN, "owner", "bank", "key-1")).thenReturn(Optional.of(held));
    decidedAs(new ScenarioDecision.Fail("rejecting", "BACEN_UNAVAILABLE"));

    var replay = create.handle(call(BY_KEY.replace("5.50", "6")), ACCOUNT, CONTEXT);

    assertThat(replay.body().httpStatus()).isEqualTo(200);
    assertThat(replay.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\",\"description\":\"d\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\","
                + "\"completedAt\":\"2026-12-04T10:00:05.123456Z\"}");
    assertThat(replay.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(replay.providerObjectId()).isEqualTo(held.address().encoded());
    assertThat(replay.scenarioId()).isEqualTo("rejecting");
    assertThat(decided).hasSize(2);
    assertThat(decided.getLast().storyKey()).isEqualTo(decided.getFirst().storyKey());
    assertThat(decided.getLast().amount().number())
        .as("a replay is judged as the reversal its key holds, whatever amount it sends")
        .contains(new BigDecimal("5.50"));
    decidedAs(new ScenarioDecision.Pend("pending", Duration.ofSeconds(30), "AM04", null));
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).scenarioId()).isEqualTo("pending");
    var fault = new TransportFault.ServerError(503);
    decidedAs(
        new ScenarioDecision.Preempt(
            "instead",
            ((TransportFault.WithoutTheOperation.Answered) fault.answeredWithoutTheOperation())
                .delivery()));
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).insteadOfTheOperation().httpStatus())
        .isEqualTo(503);
    verify(reversals, times(1)).insert(any());
    verify(receipts, times(1)).debit(any(), anyString(), anyString(), any());
    verify(reversals, times(1)).record(any(), any(), any());
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(
            ExchangeVerdict.FIRST_REQUEST,
            ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS,
            ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS);
  }

  @Test
  void refusals_and_rejections_are_answered_before_any_scenario_is_consulted() {
    create.handle(call("[]"), ACCOUNT, CONTEXT);
    create.handle(
        call(BY_KEY),
        ACCOUNT,
        new AutraCallContext(
            RUN, "owner", PAID.plus(Duration.ofDays(90)), ObjectOrigin.PROVIDER_API));
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(BigDecimal.ONE);
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).body().httpStatus()).isEqualTo(422);
    verifyNoInteractions(engine);
  }

  @Test
  void the_balance_check_holds_back_reversals_bound_to_fail_until_they_land() {
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("5.50"));
    when(reversals.ofAccount(RUN, "owner", "bank"))
        .thenReturn(
            List.of(
                ReversalFixtures.reversal(
                    "failing",
                    "3.50",
                    PixReversalReason.REFUND,
                    null,
                    PAID,
                    NOW,
                    PixReversalStatus.FAILED,
                    "AM04"),
                ReversalFixtures.reversal(
                    "rejected",
                    "2",
                    PixReversalReason.REFUND,
                    null,
                    PAID,
                    PAID,
                    PixReversalStatus.REJECTED,
                    "AM04")));

    assertThat(
            create
                .handle(
                    call(BY_KEY),
                    ACCOUNT,
                    new AutraCallContext(RUN, "owner", NOW.minusNanos(1), ObjectOrigin.UI))
                .body()
                .text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The account balance does"
                + " not cover the reversal amount.\"}]}");
    var landed = create.handle(call(BY_KEY.replace("key-1", "key-2")), ACCOUNT, CONTEXT);
    assertThat(landed.body().httpStatus())
        .as("once the failure has landed its amount is no longer held from the balance")
        .isEqualTo(200);
    var stored = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals, times(2)).insert(stored.capture());
    assertThat(stored.getAllValues())
        .extracting(PixReversal::businessKey, PixReversal::landsAs)
        .containsExactly(
            tuple("key-1", PixReversalStatus.FAILED), tuple("key-2", PixReversalStatus.COMPLETED));
    verify(receipts, times(1)).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
  }

  @Test
  void an_admitted_reversal_is_stored_debited_answered_accepted_and_recorded_under_its_key() {
    var result = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    PixReversal stored = captured.getValue();
    assertThat(stored.run()).isEqualTo(RUN);
    assertThat(stored.address())
        .isEqualTo(new PixReversalAddress("owner", "bank", "00112233-4455-6677-8899-aabbccddeeff"));
    assertThat(stored.original()).isEqualTo(ORIGINAL);
    assertThat(stored.originalBusinessKey()).isEqualTo(PAID_CHARGE.txId());
    assertThat(stored.originalEndToEnd()).isEqualTo("E2E");
    assertThat(stored.businessKey()).isEqualTo("key-1");
    assertThat(stored.amount().toString()).isEqualTo("5.50");
    assertThat(stored.reason()).isEqualTo(PixReversalReason.REFUND);
    assertThat(stored.description()).isEqualTo("d");
    assertThat(stored.createdAt()).isEqualTo(STORED);
    assertThat(stored.landsAt()).isEqualTo(STORED);
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(stored.lastError()).isNull();
    assertThat(stored.answeredCompleted()).isFalse();
    assertThat(stored.released()).as("an accepted reversal is stored unreleased").isFalse();
    assertThat(stored.origin()).isEqualTo(ObjectOrigin.UI);
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\",\"description\":\"d\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\"}");
    assertThat(result.providerObjectId()).isEqualTo(stored.address().encoded());
    verify(receipts).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
    var exchange =
        history
            .exchanges(mechanisms, new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10))
            .exchanges()
            .getFirst();
    assertThat(exchange.keyValue()).isEqualTo("key-1");
    assertThat(exchange.scope().dimensions())
        .containsEntry("accountUuid", "bank")
        .containsEntry("operation", CreatePixReversal.OPERATION);
    assertThat(exchange.requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(ExchangeVerdict.FIRST_REQUEST);
    assertThat(exchange.requests()).extracting(KeyedRequest::stateChanged).containsExactly(true);
  }

  @Test
  void a_fixed_success_answers_the_reversal_completed_debits_it_and_records_no_event() {
    when(subscriptions.find(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub",
                    "tenant",
                    "https://merchant.example/callback",
                    List.of("*"),
                    true,
                    PAID,
                    PAID)));
    decidedAs(new ScenarioDecision.Proceed("in-the-response"));

    var result = create.handle(call(BY_KEY), CORRELATING, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.landsAt()).isEqualTo(STORED);
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(stored.lastError()).isNull();
    assertThat(stored.answeredCompleted()).isTrue();
    assertThat(stored.released()).isFalse();
    assertThat(result.scenarioId()).isEqualTo("in-the-response");
    assertThat(result.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\",\"description\":\"d\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\","
                + "\"completedAt\":\"2026-12-04T10:00:05.123456Z\"}");
    verify(receipts).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(subscriptions, dispatcher);
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::verdict, KeyedRequest::stateChanged)
        .containsExactly(tuple(ExchangeVerdict.FIRST_REQUEST, true));
  }

  @Test
  void an_admitted_reversal_records_its_completed_event_and_queues_it_to_a_matching_subscription() {
    when(subscriptions.find(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub",
                    "tenant",
                    "https://merchant.example/callback",
                    List.of("*"),
                    true,
                    PAID,
                    PAID)));
    when(dispatcher.schedule(any())).thenReturn(List.of());

    create.handle(call(BY_KEY), CORRELATING, CONTEXT);

    var stored = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(stored.capture());
    assertThat(stored.getValue().endToEnd()).isEqualTo("E00000000202612041000ABCDEF12345");
    var event = ArgumentCaptor.forClass(PixReversalCompletedEvent.class);
    verify(reversals).record(eq(RUN), eq(stored.getValue().address()), event.capture());
    assertThat(event.getValue().body())
        .isEqualTo(
            "{\"eventId\":\"01a2407f-2903-7abc-8def-1234567890ab\","
                + "\"eventType\":\"pix_reversal.completed\","
                + "\"occurredAt\":\"2026-12-04T10:00:05.123456Z\",\"tenantId\":\"tenant\","
                + "\"status\":\"COMPLETED\",\"userDocument\":\"12345678000190\","
                + "\"ownerId\":\"owner-1\",\"accountUuid\":\"bank\","
                + "\"endToEnd\":\"E00000000202612041000ABCDEF12345\",\"amount\":5.50,"
                + "\"counterpartyName\":\"Payer Name\",\"operationData\":{"
                + "\"txId\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\","
                + "\"paidAt\":\"2026-12-04T10:00:05.123456Z\","
                + "\"creditor\":{\"name\":\"Payer Name\"},"
                + "\"reversalId\":\"00112233-4455-6677-8899-aabbccddeeff\","
                + "\"idempotencyKey\":\"key-1\"}}");
    assertThat(event.getValue().eventId()).isEqualTo("01a2407f-2903-7abc-8def-1234567890ab");
    assertThat(event.getValue().occurredAt()).isEqualTo(STORED);
    var sent = ArgumentCaptor.forClass(WebhookDeliveryRequest.class);
    verify(dispatcher).schedule(sent.capture());
    assertThat(sent.getValue().eventType()).isEqualTo("pix_reversal.completed");
    assertThat(sent.getValue().eventId()).isEqualTo(event.getValue().eventId());
    assertThat(sent.getValue().providerObjectId()).isEqualTo(stored.getValue().address().encoded());
    assertThat(sent.getValue().payload().body())
        .isEqualTo(event.getValue().body().getBytes(StandardCharsets.UTF_8));
    assertThat(sent.getValue().delay()).isNull();
  }

  @Test
  void a_keyless_reversal_under_correlation_names_its_id_and_no_idempotency_key() {
    String keyless = BY_KEY.replace(",\"idempotencyKey\":\"key-1\"", "");

    create.handle(call(keyless), CORRELATING, CONTEXT);

    var event = ArgumentCaptor.forClass(PixReversalCompletedEvent.class);
    verify(reversals).record(eq(RUN), any(), event.capture());
    assertThat(event.getValue().body())
        .endsWith(
            "\"creditor\":{\"name\":\"Payer Name\"},"
                + "\"reversalId\":\"ffeeddcc-bbaa-9988-7766-554433221100\"}}")
        .doesNotContain("idempotencyKey");
  }

  @Test
  void a_replay_whatever_its_body_and_a_refusal_record_and_queue_no_event() {
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    when(reversals.underKey(RUN, "owner", "bank", "key-1"))
        .thenReturn(Optional.of(captured.getValue()));
    var replay = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var otherBody = create.handle(call(BY_KEY.replace("5.50", "6")), ACCOUNT, CONTEXT);
    var refusal =
        create.handle(
            call(BY_KEY.replace("key-1", "key-2")),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", PAID.plus(Duration.ofDays(90)), ObjectOrigin.PROVIDER_API));
    assertThat(replay.body().httpStatus()).isEqualTo(200);
    assertThat(otherBody.body().httpStatus()).isEqualTo(200);
    assertThat(otherBody.body().bytes()).containsExactly(replay.body().bytes());
    assertThat(refusal.body().httpStatus()).isEqualTo(409);
    assertThat(refusal.body().text()).contains("REFUND_WINDOW_EXPIRED");
    verify(reversals, times(1)).record(any(), any(), any());
    verify(subscriptions, times(1)).find(any(), anyString());
  }

  @Test
  void a_request_without_a_key_starts_the_chain_of_its_generated_business_key() {
    String keyless = BY_KEY.replace(",\"idempotencyKey\":\"key-1\"", "");
    var result = create.handle(call(keyless), ACCOUNT, CONTEXT);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    String generated = "00112233-4455-4677-8899-aabbccddeeff";
    assertThat(captured.getValue().businessKey()).isEqualTo(generated);
    assertThat(result.body().fields()).containsEntry("businessKey", List.of(generated));
    verify(reversals, times(1)).underKey(any(), anyString(), anyString(), anyString());
    verify(reversals).underKey(RUN, "owner", "bank", generated);
    when(reversals.underKey(RUN, "owner", "bank", generated))
        .thenReturn(Optional.of(captured.getValue()));
    String keyed = keyless.replace("}", ",\"idempotencyKey\":\"" + generated + "\"}");
    var replay = create.handle(call(keyed), ACCOUNT, CONTEXT);
    assertThat(replay.body().fields())
        .containsEntry("id", List.of("ffeeddcc-bbaa-9988-7766-554433221100"))
        .containsEntry("businessKey", List.of(generated))
        .containsEntry("status", List.of("COMPLETED"));
    var otherBody = create.handle(call(keyed.replace("5.50", "6")), ACCOUNT, CONTEXT);
    assertThat(otherBody.body().httpStatus()).isEqualTo(200);
    assertThat(otherBody.body().bytes()).containsExactly(replay.body().bytes());
    verify(reversals, times(1)).insert(any());
    var exchange =
        history
            .exchanges(mechanisms, new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10))
            .exchanges()
            .getFirst();
    assertThat(exchange.keyValue()).isEqualTo(generated);
    assertThat(exchange.requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(
            ExchangeVerdict.FIRST_REQUEST,
            ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS,
            ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS);
    assertThat(exchange.requests())
        .extracting(KeyedRequest::stateChanged)
        .containsExactly(true, false, false);
  }

  @Test
  void a_generated_business_key_another_reversal_holds_is_drawn_again_before_the_decision() {
    String keyless = BY_KEY.replace(",\"idempotencyKey\":\"key-1\"", "");
    String taken = "00112233-4455-4677-8899-aabbccddeeff";
    when(reversals.underKey(RUN, "owner", "bank", taken))
        .thenReturn(Optional.of(ReversalFixtures.reversal("held", "1", PAID)));
    when(ids.hex(32))
        .thenReturn(
            "00112233445566778899aabbccddeeff",
            "ffeeddccbbaa99887766554433221100",
            "0123456789abcdef0123456789abcdef");

    var result = create.handle(call(keyless), ACCOUNT, CONTEXT);

    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(stored().businessKey()).isEqualTo("ffeeddcc-bbaa-4988-b766-554433221100");
    assertThat(stored().address().id()).isEqualTo("01234567-89ab-cdef-0123-456789abcdef");
    assertThat(decided).hasSize(1);
    assertThat(decided.getFirst().storyKey())
        .isEqualTo(
            "pix-banking-reversal:"
                + log.fingerprintOf(
                    RUN,
                    new FingerprintedRequest(
                        "POST",
                        AutraPixBanking.REVERSALS_PATH,
                        Map.of(
                            "accountId",
                            List.of("owner"),
                            "accountUuid",
                            List.of("bank"),
                            "idempotencyKey",
                            List.of("ffeeddcc-bbaa-4988-b766-554433221100")))));
  }

  @Test
  void
      a_generated_business_key_that_stays_taken_fails_naming_the_business_key_and_decides_nothing() {
    String keyless = BY_KEY.replace(",\"idempotencyKey\":\"key-1\"", "");
    String taken = "00112233-4455-4677-8899-aabbccddeeff";
    when(reversals.underKey(RUN, "owner", "bank", taken))
        .thenReturn(Optional.of(ReversalFixtures.reversal("held", "1", PAID)));
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");

    assertThatThrownBy(() -> create.handle(call(keyless), ACCOUNT, CONTEXT))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No unused reversal businessKey could be generated in 5 attempts.");
    verify(reversals, times(5)).underKey(RUN, "owner", "bank", taken);
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    assertThat(decided).isEmpty();
  }

  @Test
  void an_admission_releases_the_landed_failures_before_it_reads_the_original_and_the_balance() {
    var order = inOrder(reversals, charges, receipts);

    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    order.verify(reversals).releaseLandedFailures(RUN, "owner", "bank", STORED);
    order.verify(charges).underKey(RUN, "owner", "bank", PAID_CHARGE.txId());
    order.verify(receipts).balance(RUN, "owner", "bank");
    PixReversal held = stored();
    when(reversals.underKey(RUN, "owner", "bank", "key-1")).thenReturn(Optional.of(held));
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    verify(reversals, times(1)).releaseLandedFailures(any(), anyString(), anyString(), any());
  }

  @Test
  void the_same_key_answers_the_held_reversal_at_the_run_clock_whatever_the_body_says() {
    decidedAs(new ScenarioDecision.Pend("pending", Duration.ofSeconds(30), "AM04", null));
    var first = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    when(reversals.underKey(RUN, "owner", "bank", "key-1"))
        .thenReturn(Optional.of(captured.getValue()));
    decidedAs(new ScenarioDecision.NoScenario());
    var before = new AutraCallContext(RUN, "owner", NOW.plusSeconds(10), ObjectOrigin.PROVIDER_API);
    var after = new AutraCallContext(RUN, "owner", NOW.plusSeconds(60), ObjectOrigin.PROVIDER_API);

    var stillAccepted = create.handle(call(BY_KEY.replace("5.50", "5.5")), ACCOUNT, before);
    var landed =
        create.handle(
            call(
                BY_KEY
                    .replace("5.50", "6")
                    .replace("REFUND", "MED_FRAUD")
                    .replace("\"description\":\"d\"", "\"description\":\"other\"")),
            ACCOUNT,
            after);

    assertThat(stillAccepted.body().bytes()).containsExactly(first.body().bytes());
    assertThat(landed.body().httpStatus()).isEqualTo(200);
    assertThat(landed.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\",\"description\":\"d\","
                + "\"lastError\":\"AM04\",\"createdAt\":\"2026-12-04T10:00:05.123456Z\","
                + "\"failedAt\":\"2026-12-04T10:00:35.123456Z\"}");
    assertThat(landed.providerObjectId()).isEqualTo(first.providerObjectId());
    verify(reversals, times(1)).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, times(1)).releaseLandedFailures(any(), anyString(), anyString(), any());
    assertThat(
            history
                .exchanges(mechanisms, new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10))
                .exchanges()
                .getFirst()
                .requests())
        .extracting(KeyedRequest::verdict, KeyedRequest::httpStatus)
        .containsExactly(
            tuple(ExchangeVerdict.FIRST_REQUEST, 200),
            tuple(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS, 200),
            tuple(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS, 200));
  }

  @Test
  void the_business_key_reference_wins_over_the_end_to_end_one() {
    create.handle(
        call(
            BY_KEY.replace(
                "\"originalBusinessKey\"",
                "\"originalEndToEnd\":\"other\",\"originalReceivedId\":\"R\",\"originalBusinessKey\"")),
        ACCOUNT,
        CONTEXT);
    verify(charges).underKey(RUN, "owner", "bank", PAID_CHARGE.txId());
    verify(charges, never()).paidWith(any(), anyString(), anyString(), anyString());
    create.handle(
        call(
            "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"REFUND\"}"),
        ACCOUNT,
        CONTEXT);
    verify(charges).paidWith(RUN, "owner", "bank", "E2E");
    verify(reversals, times(2)).insert(any());
  }

  @Test
  void a_received_id_beside_an_end_to_end_wins_and_is_not_found() {
    var refused =
        create.handle(
            call(
                "{\"accountUuid\":\"bank\",\"originalReceivedId\":\"R\",\"originalEndToEnd\":\"E2E\",\"amount\":1,\"reason\":\"REFUND\"}"),
            ACCOUNT,
            CONTEXT);
    assertThat(refused.body().httpStatus()).isEqualTo(404);
    assertThat(refused.body().text()).contains("ORIGINAL_NOT_FOUND");
    verifyNoInteractions(charges);
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
  }

  @Test
  void an_original_the_account_does_not_hold_paid_is_not_found() {
    var receivedOnly =
        create.handle(
            call(
                "{\"accountUuid\":\"bank\",\"originalReceivedId\":\"R\",\"amount\":1,\"reason\":\"REFUND\"}"),
            ACCOUNT,
            CONTEXT);
    assertThat(receivedOnly.body().httpStatus()).isEqualTo(404);
    assertThat(receivedOnly.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"ORIGINAL_NOT_FOUND\",\"msg\":\"No received Pix of this"
                + " account matches the original reference.\"}]}");
    verifyNoInteractions(charges);
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(
            Optional.of(
                new PixCharge(
                    RUN,
                    ORIGINAL,
                    PAID_CHARGE.txId(),
                    "pix-key",
                    new BigDecimal("20"),
                    60,
                    PAID,
                    PAID.plusSeconds(60),
                    "qr",
                    "fp",
                    "{}",
                    ObjectOrigin.PROVIDER_API,
                    null,
                    List.of())));
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).body().text())
        .contains("ORIGINAL_NOT_FOUND");
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId())).thenReturn(Optional.empty());
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).body().httpStatus()).isEqualTo(404);
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
  }

  @Test
  void a_closed_window_answers_its_code_and_stores_debits_and_records_nothing() {
    var expired =
        create.handle(
            call(BY_KEY),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", PAID.plus(Duration.ofDays(90)), ObjectOrigin.PROVIDER_API));
    assertThat(expired.body().httpStatus()).isEqualTo(409);
    assertThat(expired.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"REFUND_WINDOW_EXPIRED\",\"msg\":\"A REFUND reversal is"
                + " accepted for 90 days after the original Pix was paid.\"}]}");
    assertThat(expired.providerObjectId()).isNull();
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    assertThat(history.recorded()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"5.50", "20.01"})
  void a_run_clock_past_the_years_an_end_to_end_names_is_refused_before_anything_is_stored(
      String amount) {
    Instant lastYear = Instant.parse("9999-12-31T23:00:00Z");
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(
            Optional.of(
                new PixCharge(
                    RUN,
                    ORIGINAL,
                    PAID_CHARGE.txId(),
                    "pix-key",
                    new BigDecimal("20.00"),
                    60,
                    lastYear,
                    lastYear.plusSeconds(60),
                    "qr",
                    "fp",
                    "{}",
                    ObjectOrigin.PROVIDER_API,
                    new PixReceipt("E2E", lastYear, "event", "tenant", PAYER, ObjectOrigin.UI),
                    List.of())));

    var refused =
        create.handle(
            call(BY_KEY.replace("5.50", amount)),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", Instant.parse("+10000-01-01T00:00:00Z"), ObjectOrigin.UI));

    assertThat(refused.body().httpStatus()).isEqualTo(422);
    assertThat(refused.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"END_TO_END_YEAR_OUT_OF_RANGE\",\"msg\":\"A Pix endToEnd"
                + " names a four-digit year, so a reversal is accepted only while the run clock"
                + " reads 1970 through 9999.\"}]}");
    assertThat(refused.providerObjectId()).isNull();
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    assertThat(history.recorded()).isEmpty();
    assertThat(decided).isEmpty();
  }

  @Test
  void the_last_microsecond_an_end_to_end_names_still_accepts_a_reversal() {
    Instant lastYear = Instant.parse("9999-12-31T23:00:00Z");
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(
            Optional.of(
                new PixCharge(
                    RUN,
                    ORIGINAL,
                    PAID_CHARGE.txId(),
                    "pix-key",
                    new BigDecimal("20.00"),
                    60,
                    lastYear,
                    lastYear.plusSeconds(60),
                    "qr",
                    "fp",
                    "{}",
                    ObjectOrigin.PROVIDER_API,
                    new PixReceipt("E2E", lastYear, "event", "tenant", PAYER, ObjectOrigin.UI),
                    List.of())));

    var accepted =
        create.handle(
            call(BY_KEY),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", Instant.parse("9999-12-31T23:59:59.999999999Z"), ObjectOrigin.UI));

    assertThat(accepted.body().httpStatus()).isEqualTo(200);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    assertThat(captured.getValue().endToEnd()).isEqualTo("E00000000999912312359ABCDEF12345");
  }

  @Test
  void a_closed_window_is_answered_before_the_remainder_and_the_balance_are_judged() {
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(
            Optional.of(
                PAID_CHARGE.withReversals(List.of(ReversalFixtures.reversal("held", "20", PAID)))));
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(BigDecimal.ZERO);

    var expired =
        create.handle(
            call(BY_KEY),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", PAID.plus(Duration.ofDays(90)), ObjectOrigin.PROVIDER_API));

    assertThat(expired.body().httpStatus()).isEqualTo(409);
    assertThat(expired.body().text()).contains("REFUND_WINDOW_EXPIRED");
    verify(reversals, never()).insert(any());
    verify(receipts, never()).balance(any(), anyString(), anyString());
  }

  @Test
  void a_reversal_above_the_remaining_value_is_stored_failed_and_answered_422_naming_the_rule() {
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(
            Optional.of(
                PAID_CHARGE.withReversals(List.of(ReversalFixtures.reversal("held", "15", PAID)))));

    var exceeding = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    PixReversal stored = stored();
    assertThat(stored.address())
        .isEqualTo(new PixReversalAddress("owner", "bank", "00112233-4455-6677-8899-aabbccddeeff"));
    assertThat(stored.businessKey()).isEqualTo("key-1");
    assertThat(stored.amount().toString()).isEqualTo("5.50");
    assertThat(stored.createdAt()).isEqualTo(STORED);
    assertThat(stored.landsAt())
        .as("a rejection lands at the moment it is created")
        .isEqualTo(STORED);
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.readsBeforeLanding()).isEqualTo(PixReversalStatus.ACCEPTED);
    assertThat(stored.lastError())
        .isEqualTo("The reversals of the original Pix would exceed its amount.");
    assertThat(stored.released())
        .as("a rejection is created released, so it never holds the balance or the original")
        .isTrue();
    assertThat(exceeding.body().httpStatus()).isEqualTo(422);
    assertThat(exceeding.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The reversals of the"
                + " original Pix would exceed its amount.\"}]}");
    assertThat(exceeding.outcome()).isEqualTo(ProviderOutcome.FAILURE);
    assertThat(exceeding.providerObjectId())
        .isEqualTo(
            "pix-banking:reversal:b3duZXI:YmFuaw:MDAxMTIyMzMtNDQ1NS02Njc3LTg4OTktYWFiYmNjZGRlZWZm");
    assertThat(exceeding.refusal()).isEqualTo(RefusalSubject.theObject(stored.address().encoded()));
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(subscriptions, dispatcher, engine);
  }

  @Test
  void a_reversal_the_balance_cannot_cover_is_stored_failed_and_recorded_as_the_first_exchange() {
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("5.49"));

    var poor =
        create.handle(
            call(BY_KEY),
            ACCOUNT,
            new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.CONTROL_API));

    PixReversal stored = stored();
    assertThat(stored.landsAs()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.landsAt()).isEqualTo(STORED);
    assertThat(stored.lastError())
        .isEqualTo("The account balance does not cover the reversal amount.");
    assertThat(stored.released()).isTrue();
    assertThat(stored.origin()).isEqualTo(ObjectOrigin.CONTROL_API);
    assertThat(stored.description()).isEqualTo("d");
    assertThat(poor.body().httpStatus()).isEqualTo(422);
    assertThat(poor.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"REVERSAL_REJECTED\",\"msg\":\"The account balance does"
                + " not cover the reversal amount.\"}]}");
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    verify(reversals, never()).record(any(), any(), any());
    verifyNoInteractions(subscriptions, dispatcher, engine);
    var exchange = onlyExchange();
    assertThat(exchange.keyValue()).isEqualTo("key-1");
    assertThat(exchange.requests())
        .singleElement()
        .satisfies(
            first -> {
              assertThat(first.verdict()).isEqualTo(ExchangeVerdict.FIRST_REQUEST);
              assertThat(first.httpStatus()).isEqualTo(422);
              assertThat(first.providerObjectId()).isEqualTo(stored.address().encoded());
              assertThat(first.stateChanged())
                  .as("a rejection at submission creates its FAILED reversal")
                  .isTrue();
            });
  }

  @Test
  void a_keyless_rejection_holds_a_generated_business_key_and_its_exchange_is_recorded_under_it() {
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(BigDecimal.ZERO);
    String keyless = BY_KEY.replace(",\"idempotencyKey\":\"key-1\"", "");

    var rejected = create.handle(call(keyless), ACCOUNT, CONTEXT);

    assertThat(rejected.body().httpStatus()).isEqualTo(422);
    assertThat(stored().businessKey()).isEqualTo("00112233-4455-4677-8899-aabbccddeeff");
    assertThat(stored().address().id()).isEqualTo("ffeeddcc-bbaa-9988-7766-554433221100");
    verify(reversals).underKey(RUN, "owner", "bank", "00112233-4455-4677-8899-aabbccddeeff");
    assertThat(onlyExchange().keyValue()).isEqualTo("00112233-4455-4677-8899-aabbccddeeff");
  }

  @Test
  void a_replayed_rejection_answers_200_with_its_failed_reversal_and_keeps_the_deciding_rule() {
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(BigDecimal.ZERO);
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    PixReversal held = stored();
    when(reversals.underKey(RUN, "owner", "bank", "key-1")).thenReturn(Optional.of(held));
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("20.00"));
    var later = new AutraCallContext(RUN, "owner", NOW.plusSeconds(60), ObjectOrigin.PROVIDER_API);

    var replay = create.handle(call(BY_KEY.replace("5.50", "5.5")), ACCOUNT, later);
    decidedAs(new ScenarioDecision.Fail("rejecting", "BACEN_UNAVAILABLE"));
    var underARule = create.handle(call(BY_KEY.replace("5.50", "6")), ACCOUNT, later);

    assertThat(replay.body().httpStatus()).isEqualTo(200);
    assertThat(replay.body().text())
        .isEqualTo(
            "{\"id\":\"00112233-4455-6677-8899-aabbccddeeff\",\"accountUuid\":\"bank\","
                + "\"originalBusinessKey\":\"TXIDTXIDTXIDTXIDTXIDTXIDTX\",\"businessKey\":\"key-1\","
                + "\"amount\":5.50,\"currency\":\"BRL\",\"reason\":\"REFUND\","
                + "\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\",\"description\":\"d\","
                + "\"lastError\":\"The account balance does not cover the reversal amount.\","
                + "\"createdAt\":\"2026-12-04T10:00:05.123456Z\","
                + "\"failedAt\":\"2026-12-04T10:00:05.123456Z\"}");
    assertThat(replay.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(replay.refusal()).isNull();
    assertThat(replay.providerObjectId()).isEqualTo(held.address().encoded());
    assertThat(replay.scenarioId()).isNull();
    assertThat(underARule.body().bytes()).containsExactly(replay.body().bytes());
    assertThat(underARule.scenarioId())
        .as("a replay of a FAILED reversal keeps the rule that decided it")
        .isEqualTo("rejecting");
    assertThat(decided)
        .as("the rejection consulted no rule and each replay passed through the decision")
        .hasSize(2);
    verify(reversals, times(1)).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::verdict, KeyedRequest::httpStatus, KeyedRequest::stateChanged)
        .containsExactly(
            tuple(ExchangeVerdict.FIRST_REQUEST, 422, true),
            tuple(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS, 200, false),
            tuple(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS, 200, false));
  }

  @Test
  void a_replayed_rejection_answered_instead_by_a_rule_records_nothing_under_the_key() {
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(BigDecimal.ZERO);
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    PixReversal held = stored();
    when(reversals.underKey(RUN, "owner", "bank", "key-1")).thenReturn(Optional.of(held));
    var fault = new TransportFault.ServerError(503);
    decidedAs(
        new ScenarioDecision.Preempt(
            "instead",
            ((TransportFault.WithoutTheOperation.Answered) fault.answeredWithoutTheOperation())
                .delivery()));

    var replay = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    assertThat(replay.insteadOfTheOperation().httpStatus()).isEqualTo(503);
    assertThat(onlyExchange().requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(ExchangeVerdict.FIRST_REQUEST);
  }

  @Test
  void invalid_input_and_a_foreign_account_are_refused_before_any_lookup() {
    var invalid = create.handle(call("[]"), ACCOUNT, CONTEXT);
    assertThat(invalid.body().httpStatus()).isEqualTo(400);
    assertThat(invalid.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"BAD_REQUEST\",\"msg\":\"A JSON object is required.\"}]}");
    var foreign =
        create.handle(
            call(BY_KEY),
            new PixBankingAccounts.Account(
                "other", "tenant", "12345678000190", "owner-0001", Set.of()),
            CONTEXT);
    assertThat(foreign.body().httpStatus()).isEqualTo(404);
    assertThat(foreign.body().text()).contains("ACCOUNT_NOT_FOUND");
    verifyNoInteractions(charges, reversals, receipts);
  }

  @Test
  void a_debit_that_finds_no_balance_row_fails_the_transaction_instead_of_answering() {
    when(receipts.debit(any(), anyString(), anyString(), any())).thenReturn(0);

    assertThatThrownBy(() -> create.handle(call(BY_KEY), ACCOUNT, CONTEXT))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("A Pix Banking reversal debits an account with no balance.");
  }

  @Test
  void identifier_collisions_retry_and_exhaustion_is_explicit() {
    when(ids.hex(11)).thenReturn("AAAAAAAAAAA", "BBBBBBBBBBB");
    when(reversals.insert(any())).thenReturn(false, true);
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).body().httpStatus()).isEqualTo(200);
    var attempts = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals, times(2)).insert(attempts.capture());
    assertThat(attempts.getAllValues())
        .extracting(PixReversal::endToEnd)
        .containsExactly("E00000000202612041000AAAAAAAAAAA", "E00000000202612041000BBBBBBBBBBB");
    when(reversals.insert(any())).thenReturn(false);
    assertThatThrownBy(() -> create.handle(call(BY_KEY), ACCOUNT, CONTEXT))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No unused reversal id and endToEnd could be generated in 5 attempts.");
    verify(reversals, times(7)).insert(any());
    verify(receipts, times(1)).debit(any(), anyString(), anyString(), any());
  }

  private static AutraApiCall call(String body) {
    return AutraApiCall.of("POST", AutraPixBanking.REVERSALS_PATH, Map.of(), Map.of(), body);
  }
}
