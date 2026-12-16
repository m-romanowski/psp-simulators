package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.idempotency.InMemoryKeyedExchanges;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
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
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PixBankingReversalOriginationTest {
  private static final TestRunId RUN = TestRunId.of("reversal-origination-unit");
  private static final Instant PAID = Instant.parse("2026-12-04T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:05Z");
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
          new PixReceipt(
              "E2E",
              PAID,
              "event",
              "tenant",
              AutraJson.object(Map.of("name", AutraJson.text("Payer Name"))),
              ObjectOrigin.UI),
          List.of());
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixCharges charges = mock(PixCharges.class);
  private final PixReceipts receipts = mock(PixReceipts.class);
  private final PixReversals reversals = mock(PixReversals.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final KeyedExchangeLog log =
      new InMemoryKeyedExchanges()
          .logOf(
              new ProviderKeyMechanisms(
                  ProviderId.of("autra"),
                  AutraPixBanking.keys(),
                  Map.of(
                      KeyRole.DUPLICATE_DETECTION_KEY,
                      "No duplicate check on reversal.",
                      KeyRole.CORRELATION_KEY,
                      "No correlation key on reversal."),
                  answer -> answer));
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          mock(PixKeys.class),
          mock(PixSubscriptions.class),
          mock(PixBankingSecrets.class),
          ids,
          new RecordedUnitsOfWork(),
          charges,
          log,
          "https://simulator.example",
          mock(PixChargePage.class),
          new ScenarioEngine(new InMemoryScenarioRules()),
          receipts,
          mock(WebhookDispatcher.class),
          reversals);

  @BeforeEach
  void aPaidCharge() {
    when(accounts.lock(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    "bank", "tenant", "12345678000190", "owner-0001", Set.of())));
    when(charges.paidWith(RUN, "owner", "bank", "E2E")).thenReturn(Optional.of(PAID_CHARGE));
    when(receipts.balance(RUN, "owner", "bank")).thenReturn(new BigDecimal("20.00"));
    when(receipts.debit(any(), anyString(), anyString(), any())).thenReturn(1);
    when(ids.hex(32))
        .thenReturn("00112233445566778899aabbccddeeff", "ffeeddccbbaa99887766554433221100");
    when(ids.hex(20)).thenReturn("abcdef1234567890abcd");
    when(ids.hex(11)).thenReturn("abcdef12345");
    when(reversals.insert(any())).thenReturn(true);
  }

  @Test
  void a_reversal_started_from_a_screen_is_accepted_by_the_reversal_use_case_with_its_origin() {
    OriginationOutcome outcome =
        banking.originate(
            reversal(
                Map.of(
                    "originalEndToEnd",
                    "E2E",
                    "amount",
                    "5.50",
                    "reason",
                    "MED_OPERATIONAL",
                    "description",
                    "Pedido 7",
                    "idempotencyKey",
                    "refund-1"),
                ObjectOrigin.UI),
            NOW);

    var stored = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(stored.capture());
    PixReversal reversal = stored.getValue();
    assertThat(reversal.origin()).isEqualTo(ObjectOrigin.UI);
    assertThat(reversal.address().owner()).isEqualTo("owner");
    assertThat(reversal.address().account()).isEqualTo("bank");
    assertThat(reversal.original()).isEqualTo(ORIGINAL);
    assertThat(reversal.amount()).isEqualByComparingTo("5.50");
    assertThat(reversal.reason()).isEqualTo(PixReversalReason.MED_OPERATIONAL);
    assertThat(reversal.description()).isEqualTo("Pedido 7");
    assertThat(reversal.businessKey()).isEqualTo("refund-1");
    assertThat(outcome)
        .isEqualTo(
            new OriginationOutcome.Originated(
                reversal.address().encoded(),
                AutraPixBanking.reversalOrigination().whatItLeavesBehind(),
                null));
    verify(receipts).debit(RUN, "owner", "bank", new BigDecimal("5.50"));
    verify(charges, never()).insert(any());
  }

  @Test
  void a_reversal_started_through_the_control_api_records_that_origin() {
    banking.originate(
        reversal(
            Map.of("originalEndToEnd", "E2E", "amount", "1", "reason", "REFUND"),
            ObjectOrigin.CONTROL_API),
        NOW);

    var stored = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(stored.capture());
    assertThat(stored.getValue().origin()).isEqualTo(ObjectOrigin.CONTROL_API);
    assertThat(stored.getValue().description()).isNull();
  }

  @Test
  void
      a_reversal_the_use_case_rejects_is_reported_in_autras_words_and_stored_failed_with_its_origin() {
    OriginationOutcome outcome =
        banking.originate(
            reversal(
                Map.of("originalEndToEnd", "E2E", "amount", "20.01", "reason", "REFUND"),
                ObjectOrigin.UI),
            NOW);

    assertThat(outcome)
        .isEqualTo(
            new OriginationOutcome.RefusedByTheProvider(
                "Autra Banking answered HTTP 422: {\"errors\":[{\"code\":\"REVERSAL_REJECTED\","
                    + "\"msg\":\"The reversals of the original Pix would exceed its amount.\"}]}",
                null,
                "pix-banking:reversal:b3duZXI:YmFuaw:ZmZlZWRkY2MtYmJhYS05OTg4LTc3NjYtNTU0NDMzMjIxMTAw"));
    var stored = ArgumentCaptor.forClass(PixReversal.class);
    verify(reversals).insert(stored.capture());
    assertThat(stored.getValue().origin()).isEqualTo(ObjectOrigin.UI);
    assertThat(stored.getValue().landsAs()).isEqualTo(PixReversalStatus.FAILED);
    assertThat(stored.getValue().lastError())
        .isEqualTo("The reversals of the original Pix would exceed its amount.");
    verify(receipts, never()).debit(any(), anyString(), anyString(), any());
  }

  @Test
  void a_reversal_of_a_payment_the_account_never_received_is_refused_as_not_found() {
    OriginationOutcome outcome =
        banking.originate(
            reversal(
                Map.of("originalEndToEnd", "E2E-unknown", "amount", "1", "reason", "REFUND"),
                ObjectOrigin.UI),
            NOW);

    assertThat(outcome)
        .isInstanceOfSatisfying(
            OriginationOutcome.RefusedByTheProvider.class,
            refused -> assertThat(refused.inItsOwnWords()).contains("404", "ORIGINAL_NOT_FOUND"));
  }

  @Test
  void a_reversal_on_an_account_with_no_banking_identity_is_refused() {
    when(accounts.lock(RUN, "owner")).thenReturn(Optional.empty());

    assertThat(
            banking.originate(
                reversal(
                    Map.of("originalEndToEnd", "E2E", "amount", "1", "reason", "REFUND"),
                    ObjectOrigin.UI),
                NOW))
        .isInstanceOfSatisfying(
            OriginationOutcome.RefusedByTheProvider.class,
            refused -> assertThat(refused.inItsOwnWords()).contains("404", "ACCOUNT_NOT_FOUND"));
    verify(reversals, never()).insert(any());
  }

  private static OriginationRequest reversal(Map<String, String> values, ObjectOrigin origin) {
    return OriginationRequest.of(
        RUN, "owner", AutraPixBanking.reversalOrigination().name(), values, origin);
  }
}
