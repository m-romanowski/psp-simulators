package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredKey;
import dev.marcinromanowski.pspsim.kernel.spi.KeyCarriage;
import dev.marcinromanowski.pspsim.kernel.spi.KeyClaim;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunResolutionRule;
import dev.marcinromanowski.pspsim.kernel.testrun.WhereAPayerPageIsRecorded;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AutraPixBankingTest {
  private static final TestRunId RUN = TestRunId.of("banking-keys-unit");
  private static final String ACCOUNT = "merchant";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String HEX = "00112233445566778899aabbccddeeff";
  private static final String VALUE = "00112233-4455-6677-8899-aabbccddeeff";
  private static final Instant NOW = Instant.parse("2026-12-03T11:00:00Z");
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, ACCOUNT, NOW, ObjectOrigin.PROVIDER_API);

  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixKeys keys = mock(PixKeys.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final PixCharges charges = mock(PixCharges.class);
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          keys,
          mock(PixSubscriptions.class),
          mock(PixBankingSecrets.class),
          ids,
          units,
          charges,
          mock(KeyedExchangeLog.class),
          "http://simulator.test",
          mock(PixChargePage.class),
          new ScenarioEngine(new InMemoryScenarioRules()),
          mock(PixReceipts.class),
          mock(WebhookDispatcher.class),
          mock(PixReversals.class));

  @BeforeEach
  void configureOwnership() {
    when(accounts.lock(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    BANK, BANK, "12345678000190", "owner-0001", Set.of())));
  }

  @Test
  void creation_generates_an_active_key_under_the_locked_owner_and_run_clock() {
    when(ids.hex(32)).thenReturn(HEX);
    when(keys.insertIfAbsent(eq(RUN), eq(ACCOUNT), any())).thenReturn(true);

    AutraOperationResult result = banking.createKey(call("{\"type\":\"EVP\"}"), BANK, CONTEXT);

    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(result.providerObjectId()).isNull();
    assertThat(result.refusal()).isNull();
    assertThat(result.body().text())
        .isEqualTo(
            "{\"type\":\"EVP\",\"value\":\"00112233-4455-6677-8899-aabbccddeeff\","
                + "\"status\":\"ACTIVE\",\"accountId\":\"550e8400-e29b-41d4-a716-446655440000\","
                + "\"createdAt\":\"2026-12-03T11:00:00Z\"}");
    verify(keys).insertIfAbsent(RUN, ACCOUNT, new PixKey(VALUE, BANK, NOW));
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void a_key_collision_draws_another_value_without_overwriting_the_existing_key() {
    when(ids.hex(32)).thenReturn(HEX, "11112233445566778899aabbccddeeff");
    when(keys.insertIfAbsent(eq(RUN), eq(ACCOUNT), any())).thenReturn(false, true);

    assertThat(banking.createKey(call("{\"type\":\"EVP\"}"), BANK, CONTEXT).body().fields())
        .containsEntry("value", List.of("11112233-4455-6677-8899-aabbccddeeff"));
  }

  @Test
  void key_timestamps_fit_postgres_precision_before_the_creation_response_is_rendered() {
    when(ids.hex(32)).thenReturn(HEX);
    when(keys.insertIfAbsent(eq(RUN), eq(ACCOUNT), any())).thenReturn(true);
    Instant precise = Instant.parse("2026-12-03T11:00:00.123456789Z");
    AutraCallContext context =
        new AutraCallContext(RUN, ACCOUNT, precise, ObjectOrigin.PROVIDER_API);

    assertThat(banking.createKey(call("{\"type\":\"EVP\"}"), BANK, context).body().fields())
        .containsEntry("createdAt", List.of("2026-12-03T11:00:00.123456Z"));
    verify(keys)
        .insertIfAbsent(
            RUN, ACCOUNT, new PixKey(VALUE, BANK, Instant.parse("2026-12-03T11:00:00.123456Z")));
  }

  @Test
  void the_payments_an_account_received_are_offered_by_their_end_to_end() {
    when(charges.paidTo(RUN, ACCOUNT))
        .thenReturn(List.of(aPaidCharge(ACCOUNT, "TXIDPAID000000000000000001", "E2EPAID")));
    when(charges.paidTo(RUN, "someone-else"))
        .thenReturn(List.of(aPaidCharge("someone-else", "TXIDELSE000000000000000002", "E2EELSE")));

    assertThat(banking.thePaymentsReceived(RUN, ACCOUNT))
        .containsExactly(
            new AValueAFieldOffers(
                "E2EPAID", "12.34 BRL received by " + BANK + ", txId TXIDPAID000000000000000001"));
    assertThat(banking.thePaymentsReceived(RUN, "someone-else"))
        .as("the account asked about is the one whose receipts are read")
        .extracting(AValueAFieldOffers::value)
        .containsExactly("E2EELSE");
  }

  @Test
  void a_payer_naming_a_charge_its_run_holds_is_recorded_under_that_run_by_the_charge() {
    PixChargeAddress address = new PixChargeAddress(ACCOUNT, BANK, "TXIDHELD000000000000000001");
    when(charges.at(RUN, address))
        .thenReturn(Optional.of(aPaidCharge(ACCOUNT, "TXIDHELD000000000000000001", "E2EHELD")));

    WhereAPayerPageIsRecorded where =
        banking.whereItsPayerIsRecorded(RUN.value(), address.encoded());

    assertThat(where.testRunId()).isEqualTo(RUN);
    assertThat(where.rule()).isEqualTo(TestRunResolutionRule.OBJECT_CORRELATION);
  }

  @Test
  void a_payer_naming_a_charge_no_run_holds_is_recorded_under_the_run_it_named_by_no_rule() {
    PixChargeAddress address = new PixChargeAddress(ACCOUNT, BANK, "TXIDNONE000000000000000001");

    WhereAPayerPageIsRecorded where =
        banking.whereItsPayerIsRecorded(RUN.value(), address.encoded());

    assertThat(where.testRunId()).isEqualTo(RUN);
    assertThat(where.rule()).isNull();
    verify(charges).at(RUN, address);
  }

  @Test
  void a_payer_naming_a_run_no_row_can_hold_is_recorded_under_the_reserved_run_by_no_rule() {
    PixChargeAddress address = new PixChargeAddress(ACCOUNT, BANK, "TXIDHELD000000000000000001");
    when(charges.at(any(), eq(address)))
        .thenReturn(Optional.of(aPaidCharge(ACCOUNT, "TXIDHELD000000000000000001", "E2EHELD")));

    WhereAPayerPageIsRecorded where =
        banking.whereItsPayerIsRecorded("not a run", address.encoded());

    assertThat(where.testRunId()).isEqualTo(TestRunId.UNKNOWN);
    assertThat(where.rule()).isNull();
    verifyNoInteractions(charges);
  }

  private static PixCharge aPaidCharge(String owner, String txId, String endToEnd) {
    Instant paidAt = Instant.parse("2026-12-03T10:00:00Z");
    return new PixCharge(
        RUN,
        new PixChargeAddress(owner, BANK, txId),
        txId,
        "pix-key",
        new BigDecimal("12.34"),
        60,
        paidAt,
        paidAt.plusSeconds(60),
        "qr",
        "fp",
        "{}",
        ObjectOrigin.PROVIDER_API,
        new PixReceipt(endToEnd, paidAt, "event", BANK, AutraJson.empty(), ObjectOrigin.UI),
        List.of());
  }

  @Test
  void reset_clears_the_selected_runs_keys_and_all_reset_clears_the_remaining_runtime() {
    TestRunId other = TestRunId.of("banking-keys-another-unit");
    when(accounts.lock(other, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    BANK, BANK, "12345678000190", "owner-0001", Set.of())));
    when(ids.hex(32)).thenReturn(HEX);
    AutraPixBanking withStorage =
        new AutraPixBanking(
            accounts,
            new StoredKeys(),
            mock(PixSubscriptions.class),
            mock(PixBankingSecrets.class),
            ids,
            units,
            mock(PixCharges.class),
            mock(KeyedExchangeLog.class),
            "http://simulator.test",
            mock(PixChargePage.class),
            new ScenarioEngine(new InMemoryScenarioRules()),
            mock(PixReceipts.class),
            mock(WebhookDispatcher.class),
            mock(PixReversals.class));
    AutraCallContext otherContext =
        new AutraCallContext(other, ACCOUNT, NOW, ObjectOrigin.PROVIDER_API);
    withStorage.createKey(call("{\"type\":\"EVP\"}"), BANK, CONTEXT);
    withStorage.createKey(call("{\"type\":\"EVP\"}"), BANK, otherContext);
    assertThat(withStorage.hasRuntime(RUN, ACCOUNT)).isTrue();
    assertThat(withStorage.hasRuntime(other, ACCOUNT)).isTrue();

    assertThat(withStorage.clear(RUN)).isEqualTo(1);
    assertThat(withStorage.hasRuntime(RUN, ACCOUNT)).isFalse();
    assertThat(withStorage.hasRuntime(other, ACCOUNT)).isTrue();
    assertThat(withStorage.listKeys(BANK, CONTEXT).body().text()).isEqualTo("{\"items\":[]}");
    assertThat(withStorage.listKeys(BANK, otherContext).body().text()).contains(VALUE);
    assertThat(withStorage.clearAll()).isEqualTo(1);
    assertThat(withStorage.hasRuntime(other, ACCOUNT)).isFalse();
  }

  @Test
  void exhausting_the_collision_budget_rolls_back() {
    when(ids.hex(32)).thenReturn(HEX);

    assertThatThrownBy(() -> banking.createKey(call("{\"type\":\"EVP\"}"), BANK, CONTEXT))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("5 attempts");
    verify(keys, org.mockito.Mockito.times(5))
        .insertIfAbsent(RUN, ACCOUNT, new PixKey(VALUE, BANK, NOW));
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.THREW);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{",
        "[]",
        "null",
        "{\"type\":\"EVP\",\"value\":\"chosen\"}",
        "{\"type\":\"EVP\",\"deviceId\":\"device\"}",
        "{\"type\":\"EVP\",\"unknown\":true}"
      })
  void unreadable_bodies_and_extra_fields_are_refused_without_creating_a_key(String body) {
    AutraOperationResult result = banking.createKey(call(body), BANK, CONTEXT);

    assertThat(result.body().httpStatus()).isEqualTo(400);
    assertThat(result.body().text()).contains("BAD_REQUEST");
    assertThat(result.outcome()).isEqualTo(ProviderOutcome.FAILURE);
    verifyNoInteractions(keys, ids);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"type\":null}",
        "{\"type\":123}",
        "{\"type\":\"evp\"}",
        "{\"type\":\"CPF\"}",
        "{\"type\":\"EMAIL\"}"
      })
  void only_the_exact_evp_type_is_supported(String body) {
    AutraOperationResult result = banking.createKey(call(body), BANK, CONTEXT);

    assertThat(result.body().httpStatus()).isEqualTo(400);
    assertThat(result.body().text()).contains("INVALID_KEY_TYPE");
    verifyNoInteractions(keys, ids);
  }

  @Test
  void an_unknown_account_is_refused_before_body_validation() {
    when(accounts.lock(RUN, ACCOUNT)).thenReturn(Optional.empty());

    AutraOperationResult result = banking.createKey(call("{"), BANK, CONTEXT);

    assertThat(result.body().httpStatus()).isEqualTo(404);
    assertThat(result.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"ACCOUNT_NOT_FOUND\",\"msg\":\"Account not found.\"}]}");
    assertThat(result.refusal()).isEqualTo(RefusalSubject.noObjectAnsweredTo("accountId"));
    verifyNoInteractions(keys, ids);
  }

  @Test
  void a_foreign_account_is_refused_without_reading_or_creating_keys() {
    assertThat(banking.listKeys("foreign", CONTEXT).body().httpStatus()).isEqualTo(404);
    assertThat(
            banking.createKey(call("{\"type\":\"EVP\"}"), "foreign", CONTEXT).body().httpStatus())
        .isEqualTo(404);
    verifyNoInteractions(keys, ids);
  }

  @Test
  void listing_returns_the_owned_keys_under_items() {
    when(keys.of(RUN, ACCOUNT)).thenReturn(List.of(new PixKey(VALUE, BANK, NOW)));

    AutraOperationResult result = banking.listKeys(BANK, CONTEXT);

    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields()).containsEntry("items.value", List.of(VALUE));
    assertThat(result.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(result.providerObjectId()).isNull();
  }

  @Test
  void the_banking_auth_refusal_does_not_publish_an_acquiring_error_code() {
    AutraOperationResult result = AutraPixBanking.unauthenticated();

    assertThat(result.body().httpStatus()).isEqualTo(401);
    assertThat(result.body().text())
        .contains("Invalid or expired bearer token.")
        .doesNotContain("code");
    assertThat(result.outcome()).isEqualTo(ProviderOutcome.FAILURE);
  }

  private static AutraApiCall call(String body) {
    return AutraApiCall.of(
        "POST", "/v1/banking/accounts/" + BANK + "/pix-keys", Map.of(), Map.of(), body);
  }

  private static final class StoredKeys implements PixKeys {
    private final Map<TestRunId, Map<String, List<PixKey>>> stored = new LinkedHashMap<>();

    @Override
    public List<PixKey> of(TestRunId run, String accountId) {
      return stored.getOrDefault(run, Map.of()).getOrDefault(accountId, List.of());
    }

    @Override
    public boolean insertIfAbsent(TestRunId run, String accountId, PixKey key) {
      Map<String, List<PixKey>> accounts = stored.computeIfAbsent(run, _ -> new LinkedHashMap<>());
      if (accounts.values().stream()
          .flatMap(List::stream)
          .anyMatch(held -> held.value().equals(key.value()))) {
        return false;
      }
      accounts.computeIfAbsent(accountId, _ -> new ArrayList<>()).add(key);
      return true;
    }

    @Override
    public boolean hasKeys(TestRunId run, String accountId) {
      return !of(run, accountId).isEmpty();
    }

    @Override
    public int clear(TestRunId run) {
      Map<String, List<PixKey>> removed = stored.remove(run);
      return removed == null ? 0 : removed.values().stream().mapToInt(List::size).sum();
    }

    @Override
    public int clearAll() {
      int count =
          stored.values().stream()
              .flatMap(accounts -> accounts.values().stream())
              .mapToInt(List::size)
              .sum();
      stored.clear();
      return count;
    }
  }

  @Test
  void the_charge_key_replays_its_answer_on_the_charge_operation_alone() {
    DeclaredKey charge = AutraPixBanking.chargeIdempotencyKey();

    assertThat(charge.name()).isEqualTo("idempotencyKey");
    assertThat(charge.role()).isEqualTo(KeyRole.TRUE_IDEMPOTENCY_KEY);
    assertThat(charge.carriedIn()).isEqualTo(KeyCarriage.REQUEST_FIELD);
    assertThat(charge.whileItIsHeld()).isInstanceOf(KeyClaim.ClaimedBeforeTheOperationRuns.class);
    assertThat(charge.operations()).containsExactly("POST /v1/banking/pix/charges/immediate");
  }

  @Test
  void the_reversal_field_and_header_answer_the_reversal_as_it_stands_on_the_reversal_alone() {
    DeclaredKey field = AutraPixBanking.reversalIdempotencyKey();
    DeclaredKey header = AutraPixBanking.reversalIdempotencyHeader();

    assertThat(field.name()).isEqualTo("idempotencyKey");
    assertThat(field.role()).isEqualTo(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY);
    assertThat(field.carriedIn()).isEqualTo(KeyCarriage.REQUEST_FIELD);
    assertThat(field.whileItIsHeld()).isInstanceOf(KeyClaim.ClaimedBeforeTheOperationRuns.class);
    assertThat(field.operations()).containsExactly("POST /v1/banking/pix/reversals");
    assertThat(header.name()).isEqualTo("Idempotency-Key");
    assertThat(header.role()).isEqualTo(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY);
    assertThat(header.carriedIn()).isEqualTo(KeyCarriage.HEADER);
    assertThat(header.whileItIsHeld()).isInstanceOf(KeyClaim.ClaimedBeforeTheOperationRuns.class);
    assertThat(header.operations()).containsExactly("POST /v1/banking/pix/reversals");
    assertThat(AutraPixBanking.keys())
        .extracting(
            key -> key.name() + " " + key.role() + " " + key.carriedIn() + " " + key.operations())
        .containsExactly(
            "idempotencyKey TRUE_IDEMPOTENCY_KEY REQUEST_FIELD"
                + " [POST /v1/banking/pix/charges/immediate]",
            "idempotencyKey CURRENT_STATE_IDEMPOTENCY_KEY REQUEST_FIELD"
                + " [POST /v1/banking/pix/reversals]",
            "Idempotency-Key CURRENT_STATE_IDEMPOTENCY_KEY HEADER [POST /v1/banking/pix/reversals]");
  }

  @Test
  void the_reversal_address_names_the_account_the_banking_account_and_the_reversal() {
    assertThat(
            AutraPixBanking.reversalAddress(
                "merchant-1", "550e8400-e29b-41d4-a716-446655440000", "rev-1"))
        .isEqualTo(
            "pix-banking:reversal:bWVyY2hhbnQtMQ:NTUwZTg0MDAtZTI5Yi00MWQ0LWE3MTYtNDQ2NjU1NDQwMDAw:cmV2LTE");
  }
}
