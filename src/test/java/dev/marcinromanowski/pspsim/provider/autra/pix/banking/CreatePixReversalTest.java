package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.idempotency.ExchangeVerdict;
import dev.marcinromanowski.pspsim.kernel.idempotency.InMemoryKeyedExchanges;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangeQuery;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedRequest;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderKeyMechanisms;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CreatePixReversalTest {
  private static final TestRunId RUN = TestRunId.of("reversal-create-unit");
  private static final Instant PAID = Instant.parse("2026-12-04T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:05.123456789Z");
  private static final Instant STORED = Instant.parse("2026-12-04T10:00:05.123456Z");
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.UI);
  private static final PixBankingAccounts.Account ACCOUNT =
      new PixBankingAccounts.Account("bank", "tenant");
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
          new PixReceipt("E2E", PAID, "event", "tenant", AutraJson.empty(), ObjectOrigin.UI),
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
          List.of(AutraPixBanking.idempotencyKey()),
          Map.of(
              KeyRole.DUPLICATE_DETECTION_KEY,
              "No duplicate check on reversal.",
              KeyRole.CORRELATION_KEY,
              "No correlation key on reversal."),
          answer -> answer);
  private final KeyedExchangeLog log = history.logOf(mechanisms);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final WebhookDispatcher dispatcher = mock(WebhookDispatcher.class);
  private final CreatePixReversal create =
      new CreatePixReversal(
          reversals,
          charges,
          receipts,
          log,
          ids,
          new PixReversalWebhooks(reversals, new PixWebhookQueue(subscriptions, dispatcher)));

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
    when(reversals.insert(any())).thenReturn(true);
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
    assertThat(stored.fingerprint())
        .isEqualTo(log.fingerprintOf(RUN, PixReversalRequest.parsed(call(BY_KEY)).fingerprinted()));
    assertThat(stored.origin()).isEqualTo(ObjectOrigin.UI);
    assertThat(stored.originalResponse()).isEqualTo(result.body().text());
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields()).containsEntry("status", List.of("ACCEPTED"));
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
  void an_admitted_reversal_records_its_completed_event_and_queues_it_to_a_matching_subscription() {
    when(subscriptions.find(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub",
                    "tenant",
                    "https://merchant.example/callback",
                    List.of("pix_reversal.completed"),
                    true,
                    PAID,
                    PAID)));
    when(dispatcher.schedule(any())).thenReturn(List.of());

    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);

    var stored = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(stored.capture());
    var event = ArgumentCaptor.forClass(PixReversalCompletedEvent.class);
    verify(reversals).record(eq(RUN), eq(stored.getValue().address()), event.capture());
    assertThat(event.getValue())
        .isEqualTo(PixReversalCompletedEvent.of(stored.getValue(), "tenant", ids).orElseThrow());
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
  void a_replay_a_conflict_and_a_refusal_record_and_queue_no_event() {
    create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    when(reversals.underKey(RUN, "owner", "bank", "key-1"))
        .thenReturn(Optional.of(captured.getValue()));
    var replay = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var conflict = create.handle(call(BY_KEY.replace("5.50", "6")), ACCOUNT, CONTEXT);
    var refusal =
        create.handle(
            call(BY_KEY.replace("key-1", "key-2")),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", PAID.plus(Duration.ofDays(90)), ObjectOrigin.PROVIDER_API));
    assertThat(replay.body().httpStatus()).isEqualTo(200);
    assertThat(replay.body().text()).isEqualTo(captured.getValue().originalResponse());
    assertThat(conflict.body().httpStatus()).isEqualTo(409);
    assertThat(conflict.body().text()).contains("IDEMPOTENCY_CONFLICT");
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
    String generated = "ffeeddcc-bbaa-4988-b766-554433221100";
    assertThat(captured.getValue().businessKey()).isEqualTo(generated);
    assertThat(result.body().fields()).containsEntry("businessKey", List.of(generated));
    verify(reversals, never()).underKey(any(), anyString(), anyString(), anyString());
    when(reversals.underKey(RUN, "owner", "bank", generated))
        .thenReturn(Optional.of(captured.getValue()));
    String keyed = keyless.replace("}", ",\"idempotencyKey\":\"" + generated + "\"}");
    var replay = create.handle(call(keyed), ACCOUNT, CONTEXT);
    assertThat(replay.body().bytes()).containsExactly(result.body().bytes());
    var conflict = create.handle(call(keyed.replace("5.50", "6")), ACCOUNT, CONTEXT);
    assertThat(conflict.body().httpStatus()).isEqualTo(409);
    assertThat(conflict.body().text()).contains("IDEMPOTENCY_CONFLICT");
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
            ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY,
            ExchangeVerdict.CONFLICTING_PAYLOAD);
    assertThat(exchange.requests())
        .extracting(KeyedRequest::stateChanged)
        .containsExactly(true, false, false);
  }

  @Test
  void the_same_key_replays_the_stored_bytes_and_other_data_is_a_conflict() {
    var first = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    var captured = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(captured.capture());
    when(reversals.underKey(RUN, "owner", "bank", "key-1"))
        .thenReturn(Optional.of(captured.getValue()));
    var later = new AutraCallContext(RUN, "owner", NOW.plusSeconds(60), ObjectOrigin.PROVIDER_API);
    var replay = create.handle(call(BY_KEY.replace("5.50", "5.5")), ACCOUNT, later);
    assertThat(replay.body().bytes()).containsExactly(first.body().bytes());
    assertThat(replay.providerObjectId()).isEqualTo(first.providerObjectId());
    var conflict = create.handle(call(BY_KEY.replace("5.50", "6")), ACCOUNT, later);
    assertThat(conflict.body().httpStatus()).isEqualTo(409);
    assertThat(conflict.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"IDEMPOTENCY_CONFLICT\",\"msg\":\"This key was used with a"
                + " different reversal request.\"}]}");
    verify(reversals, times(1)).insert(any());
    verify(receipts, times(1)).debit(any(), anyString(), anyString(), any());
    assertThat(
            history
                .exchanges(mechanisms, new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10))
                .exchanges()
                .getFirst()
                .requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(
            ExchangeVerdict.FIRST_REQUEST,
            ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY,
            ExchangeVerdict.CONFLICTING_PAYLOAD);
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
  void a_rule_refusal_answers_its_code_and_stores_and_debits_nothing() {
    var expired =
        create.handle(
            call(BY_KEY),
            ACCOUNT,
            new AutraCallContext(
                RUN, "owner", PAID.plus(Duration.ofDays(90)), ObjectOrigin.PROVIDER_API));
    assertThat(expired.body().httpStatus()).isEqualTo(409);
    assertThat(expired.body().text()).contains("REFUND_WINDOW_EXPIRED");
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(
            Optional.of(
                PAID_CHARGE.withReversals(List.of(ReversalFixtures.reversal("held", "15", PAID)))));
    var exceeding = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    assertThat(exceeding.body().httpStatus()).isEqualTo(400);
    assertThat(exceeding.body().text()).contains("INVALID_AMOUNT");
    when(charges.underKey(RUN, "owner", "bank", PAID_CHARGE.txId()))
        .thenReturn(Optional.of(PAID_CHARGE));
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("5.49"));
    var poor = create.handle(call(BY_KEY), ACCOUNT, CONTEXT);
    assertThat(poor.body().httpStatus()).isEqualTo(409);
    assertThat(poor.body().text()).contains("INSUFFICIENT_BALANCE");
    verify(reversals, never()).insert(any());
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
    assertThat(history.recorded()).isEmpty();
  }

  @Test
  void invalid_input_and_a_foreign_account_are_refused_before_any_lookup() {
    var invalid = create.handle(call("[]"), ACCOUNT, CONTEXT);
    assertThat(invalid.body().httpStatus()).isEqualTo(400);
    assertThat(invalid.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"BAD_REQUEST\",\"msg\":\"A JSON object is required.\"}]}");
    var foreign =
        create.handle(call(BY_KEY), new PixBankingAccounts.Account("other", "tenant"), CONTEXT);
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
    when(reversals.insert(any())).thenReturn(false, true);
    assertThat(create.handle(call(BY_KEY), ACCOUNT, CONTEXT).body().httpStatus()).isEqualTo(200);
    verify(reversals, times(2)).insert(any());
    when(reversals.insert(any())).thenReturn(false);
    assertThatThrownBy(() -> create.handle(call(BY_KEY), ACCOUNT, CONTEXT))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("5 attempts");
    verify(reversals, times(7)).insert(any());
    verify(receipts, times(1)).debit(any(), anyString(), anyString(), any());
  }

  private static AutraApiCall call(String body) {
    return AutraApiCall.of("POST", AutraPixBanking.REVERSALS_PATH, Map.of(), Map.of(), body);
  }
}
