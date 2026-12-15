package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.idempotency.ExchangeVerdict;
import dev.marcinromanowski.pspsim.kernel.idempotency.InMemoryKeyedExchanges;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangeQuery;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedRequest;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderKeyMechanisms;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class CreatePixChargeTest {
  private static final TestRunId RUN = TestRunId.of("charge-unit");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00.123456Z");
  private static final String KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  private static final String REQUEST =
      "{\"accountUuid\":\"bank\",\"pixKey\":\"pix-key\",\"amount\":20,\"expirationSeconds\":60,\"idempotencyKey\":\""
          + KEY
          + "\"}";
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.PROVIDER_API);
  private static final PixBankingAccounts.Account ACCOUNT =
      new PixBankingAccounts.Account("bank", "tenant", "12345678000190", "owner-0001", Set.of());
  private final PixCharges charges = mock(PixCharges.class);
  private final PixKeys keys = mock(PixKeys.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final InMemoryKeyedExchanges history = new InMemoryKeyedExchanges();
  private final ProviderKeyMechanisms mechanisms =
      new ProviderKeyMechanisms(
          ProviderId.of("autra"),
          AutraPixBanking.keys(),
          Map.of(
              KeyRole.DUPLICATE_DETECTION_KEY,
              "No duplicate check on charge.",
              KeyRole.CORRELATION_KEY,
              "No correlation key on charge."),
          answer -> answer);
  private final KeyedExchangeLog log = history.logOf(mechanisms);
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          keys,
          mock(PixSubscriptions.class),
          mock(PixBankingSecrets.class),
          ids,
          units,
          charges,
          log,
          "https://simulator.example",
          mock(PixChargePage.class),
          new ScenarioEngine(new InMemoryScenarioRules()),
          mock(PixReceipts.class),
          mock(WebhookDispatcher.class),
          mock(PixReversals.class));
  private final CreatePixCharge create =
      new CreatePixCharge(
          charges,
          keys,
          log,
          ids,
          "https://simulator.example",
          new PixBankingScenarios(new ScenarioEngine(new InMemoryScenarioRules()), log));

  @Test
  void control_origination_without_banking_identity_is_refused() {
    when(accounts.lock(RUN, "owner")).thenReturn(Optional.empty());
    var result =
        banking.originate(
            OriginationRequest.of(
                RUN,
                "owner",
                AutraPixBanking.origination().name(),
                Map.of(),
                ObjectOrigin.CONTROL_API),
            NOW);
    assertThat(result)
        .isInstanceOfSatisfying(
            OriginationOutcome.RefusedByTheProvider.class,
            refused -> assertThat(refused.inItsOwnWords()).contains("404", "ACCOUNT_NOT_FOUND"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"60", ""})
  void control_origination_commits_the_configured_identity_and_replays_its_original_charge(
      String expiration) {
    var values = new LinkedHashMap<String, String>();
    values.put("pixKey", "pix-key");
    values.put("amount", "20.00");
    values.put("idempotencyKey", KEY);
    if (!expiration.isEmpty()) {
      values.put("expirationSeconds", expiration);
    }
    var request =
        OriginationRequest.of(
            RUN, "owner", AutraPixBanking.origination().name(), values, ObjectOrigin.UI);
    var first = banking.originate(request, NOW);
    var captured = ArgumentCaptor.forClass(PixCharge.class);
    verify(charges).insert(captured.capture());
    var charge = captured.getValue();
    assertThat(charge.address())
        .isEqualTo(new PixChargeAddress("owner", "bank", "00112233-4455-6677-8899-aabbccddeeff"));
    assertThat(charge.pixKey()).isEqualTo("pix-key");
    assertThat(charge.txId()).isEqualTo(KEY);
    assertThat(charge.amount()).isEqualByComparingTo("20");
    assertThat(charge.origin()).isEqualTo(ObjectOrigin.UI);
    assertThat(charge.expiresAt())
        .isEqualTo(charge.createdAt().plusSeconds(expiration.isEmpty() ? 86400 : 60));
    assertThat(first)
        .isEqualTo(
            new OriginationOutcome.Originated(
                charge.address().encoded(),
                AutraPixBanking.origination().whatItLeavesBehind(),
                null));
    when(charges.underKey(RUN, "owner", "bank", KEY)).thenReturn(Optional.of(charge));
    var repeated =
        banking.originate(
            OriginationRequest.of(
                RUN, "owner", request.startedAs(), values, ObjectOrigin.CONTROL_API),
            NOW.plusSeconds(86401));
    assertThat(repeated).isEqualTo(first);
    verify(charges).insert(any());
    assertThat(units.endings())
        .containsExactly(RecordedUnitsOfWork.Ending.KEPT, RecordedUnitsOfWork.Ending.KEPT);
  }

  @BeforeEach
  void activeKey() {
    when(accounts.lock(RUN, "owner")).thenReturn(Optional.of(ACCOUNT));
    when(keys.of(RUN, "owner")).thenReturn(List.of(new PixKey("pix-key", "bank", NOW)));
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(charges.insert(any())).thenReturn(true);
  }

  @Test
  void the_created_charge_answers_and_stores_the_amount_as_the_client_sent_it() {
    var created = banking.createCharge(call(REQUEST.replace(":20,", ":20.00,")), CONTEXT);
    var capture = ArgumentCaptor.forClass(PixCharge.class);
    verify(charges).insert(capture.capture());
    assertThat(created.body().text()).contains("\"amount\":20.00,");
    assertThat(capture.getValue().amount().toString()).isEqualTo("20.00");
  }

  @Test
  void creation_replay_and_conflict_preserve_one_object_and_record_the_real_key_scope() {
    var first = banking.createCharge(call(REQUEST), CONTEXT);
    var capture = ArgumentCaptor.forClass(PixCharge.class);
    verify(charges).insert(capture.capture());
    PixCharge stored = capture.getValue();
    assertThat(stored.originalResponse()).isEqualTo(first.body().text());
    assertThat(stored.qrCode())
        .contains(
            "https://simulator.example" + AutraPixBanking.PAYER_PATH,
            "testRunId=charge-unit",
            "charge=pix-banking%3Acharge%3A");
    assertThat(first.body().fields())
        .containsEntry("status", List.of("ACTIVE"))
        .containsEntry("txId", List.of(KEY));
    assertThat(first.providerObjectId()).isEqualTo(stored.address().encoded());
    when(charges.underKey(RUN, "owner", "bank", KEY)).thenReturn(Optional.of(stored));
    var later = new AutraCallContext(RUN, "owner", NOW.plusSeconds(60), ObjectOrigin.PROVIDER_API);
    var replay = banking.createCharge(call(REQUEST.replace(":20,", ":20.00,")), later);
    assertThat(replay.body().bytes()).containsExactly(first.body().bytes());
    assertThat(stored.jsonAt(later.now()).text("status")).contains("EXPIRED");
    var conflict = banking.createCharge(call(REQUEST.replace(":20,", ":21,")), later);
    assertThat(conflict.body().httpStatus()).isEqualTo(409);
    assertThat(conflict.body().text()).contains("IDEMPOTENCY_CONFLICT");
    assertThat(units.endings())
        .containsExactly(
            RecordedUnitsOfWork.Ending.KEPT,
            RecordedUnitsOfWork.Ending.KEPT,
            RecordedUnitsOfWork.Ending.KEPT);
    verify(charges, times(1)).insert(any());
    var exchange =
        history
            .exchanges(mechanisms, new KeyedExchangeQuery(RUN, Long.MAX_VALUE, 10))
            .exchanges()
            .getFirst();
    assertThat(exchange.keyValue()).isEqualTo(KEY);
    assertThat(exchange.scope().dimensions())
        .containsEntry("accountUuid", "bank")
        .containsEntry("operation", CreatePixCharge.OPERATION);
    assertThat(exchange.requests())
        .extracting(KeyedRequest::verdict)
        .containsExactly(
            ExchangeVerdict.FIRST_REQUEST,
            ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY,
            ExchangeVerdict.CONFLICTING_PAYLOAD);
    assertThat(exchange.requests())
        .extracting(KeyedRequest::stateChanged)
        .containsExactly(true, false, false);
    assertThat(stored.stateAt(NOW).identity().members())
        .containsExactly(stored.address().encoded());
    assertThat(stored.stateAt(NOW).providerObjectId()).isEqualTo(first.providerObjectId());
    assertThat(stored.stateAt(NOW.plusSeconds(60)).nativeStatus()).isEqualTo("EXPIRED");
  }

  @Test
  void invalid_json_foreign_account_and_foreign_key_create_no_charge_or_history() {
    assertThat(create.handle(call("[]"), ACCOUNT, CONTEXT).body().text())
        .contains("A JSON object is required.");
    assertThat(create.handle(call("[]"), ACCOUNT, CONTEXT).body().httpStatus()).isEqualTo(400);
    assertThat(
            create
                .handle(
                    call(REQUEST),
                    new PixBankingAccounts.Account(
                        "other", "tenant", "12345678000190", "owner-0001", Set.of()),
                    CONTEXT)
                .body()
                .text())
        .contains("ACCOUNT_NOT_FOUND");
    when(keys.of(RUN, "owner")).thenReturn(List.of(new PixKey("pix-key", "another", NOW)));
    assertThat(create.handle(call(REQUEST), ACCOUNT, CONTEXT).body().text())
        .contains("INVALID_PIX_KEY");
    when(keys.of(RUN, "owner")).thenReturn(List.of());
    assertThat(create.handle(call(REQUEST), ACCOUNT, CONTEXT).body().text())
        .contains("INVALID_PIX_KEY");
    verify(charges, never()).insert(any());
    assertThat(history.recorded()).isEmpty();
  }

  @Test
  void uuid_collisions_retry_without_replacing_a_charge_and_exhaustion_is_explicit() {
    when(charges.insert(any())).thenReturn(false, true);
    assertThat(create.handle(call(REQUEST), ACCOUNT, CONTEXT).body().httpStatus()).isEqualTo(200);
    verify(charges, times(2)).insert(any());
    when(charges.insert(any())).thenReturn(false);
    assertThatThrownBy(() -> create.handle(call(REQUEST), ACCOUNT, CONTEXT))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("5 attempts");
    verify(charges, times(7)).insert(any());
  }

  private static AutraApiCall call(String body) {
    return AutraApiCall.of("POST", AutraPixBanking.IMMEDIATE_PATH, Map.of(), Map.of(), body);
  }
}
