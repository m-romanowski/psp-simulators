package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.CHARGE;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.RUN;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.money.MonetaryOperation;
import dev.marcinromanowski.pspsim.kernel.money.OperationKind;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.spi.UnknownProviderObjectException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookNotSchedulableException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDelivery;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PixBankingReversalReadsTest {
  private static final PixReceipt RECEIPT =
      new PixReceipt("E2E", NOW, "event", "tenant", AutraJson.empty(), ObjectOrigin.UI);
  private static final PixReversal LANDED = reversal("landed", "5", NOW.plusSeconds(1));
  private static final PixReversalAddress LANDED_AT = LANDED.address();
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, "owner", NOW.plusSeconds(1), ObjectOrigin.PROVIDER_API);
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixCharges charges = mock(PixCharges.class);
  private final PixReversals reversals = mock(PixReversals.class);
  private final PixReceipts receipts = mock(PixReceipts.class);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final WebhookDispatcher dispatcher = mock(WebhookDispatcher.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          mock(PixKeys.class),
          subscriptions,
          mock(PixBankingSecrets.class),
          mock(IdGenerator.class),
          units,
          charges,
          mock(KeyedExchangeLog.class),
          "https://simulator.example",
          mock(PixChargePage.class),
          new ScenarioEngine(new InMemoryScenarioRules()),
          receipts,
          dispatcher,
          reversals);

  @Test
  void reversal_routes_without_a_banking_identity_refuse_inside_one_kept_unit() {
    assertThat(banking.createReversal(call("POST", Map.of(), "{}"), CONTEXT).body().text())
        .contains("ACCOUNT_NOT_FOUND");
    assertThat(
            banking
                .listReversals(call("GET", Map.of("accountUuid", "bank"), ""), CONTEXT)
                .body()
                .text())
        .contains("ACCOUNT_NOT_FOUND");
    assertThat(banking.getReversal(call("GET", Map.of(), ""), "landed", CONTEXT).body().text())
        .contains("REVERSAL_NOT_FOUND");
    assertThat(units.endings())
        .containsExactly(
            RecordedUnitsOfWork.Ending.KEPT,
            RecordedUnitsOfWork.Ending.KEPT,
            RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void a_reversal_is_created_and_listed_under_the_locked_account() {
    locked();
    assertThat(
            banking
                .createReversal(
                    call(
                        "POST",
                        Map.of(),
                        "{\"accountUuid\":\"bank\",\"originalReceivedId\":\"R\",\"amount\":1,\"reason\":\"REFUND\"}"),
                    CONTEXT)
                .body()
                .text())
        .contains("ORIGINAL_NOT_FOUND");
    when(reversals.ofAccount(RUN, "owner", "bank")).thenReturn(List.of(LANDED));
    assertThat(
            banking
                .listReversals(call("GET", Map.of("accountUuid", "bank"), ""), CONTEXT)
                .body()
                .text())
        .startsWith("{\"items\":[{\"id\":\"landed\"");
  }

  @Test
  void a_reversal_is_read_by_id_only_on_its_own_account() {
    locked();
    when(reversals.byId(RUN, "owner", "bank", "landed")).thenReturn(Optional.of(LANDED));
    var read = banking.getReversal(call("GET", Map.of(), ""), "landed", CONTEXT);
    assertThat(read.body().httpStatus()).isEqualTo(200);
    assertThat(read.body().fields())
        .containsEntry("status", List.of("COMPLETED"))
        .containsEntry("completedAt", List.of(NOW.plusSeconds(1).toString()));
    assertThat(read.providerObjectId()).isEqualTo(LANDED_AT.encoded());
    assertThat(
            banking
                .getReversal(call("GET", Map.of("accountUuid", "bank"), ""), "landed", CONTEXT)
                .body()
                .httpStatus())
        .isEqualTo(200);
    for (Map<String, String> foreign :
        List.of(Map.of("accountUuid", "other"), Map.of("accountUuid", ""))) {
      var refused = banking.getReversal(call("GET", foreign, ""), "landed", CONTEXT);
      assertThat(refused.body().httpStatus()).isEqualTo(404);
      assertThat(refused.body().text())
          .isEqualTo(
              "{\"errors\":[{\"code\":\"REVERSAL_NOT_FOUND\",\"msg\":\"Reversal not found.\"}]}");
    }
    assertThat(
            banking.getReversal(call("GET", Map.of(), ""), "missing", CONTEXT).body().httpStatus())
        .isEqualTo(404);
  }

  @Test
  void state_batch_cursor_and_pages_include_reversals_beside_charges() {
    PixCharge paid = paidCharge(List.of(LANDED));
    when(charges.at(RUN, CHARGE)).thenReturn(Optional.of(paid));
    when(reversals.at(RUN, LANDED_AT)).thenReturn(Optional.of(LANDED));
    assertThat(banking.state(RUN, LANDED_AT.encoded(), NOW.plusSeconds(1)))
        .contains(LANDED.stateAt(NOW.plusSeconds(1)));
    assertThat(banking.state(RUN, CHARGE.encoded(), NOW.plusSeconds(1)))
        .contains(paid.stateAt(NOW.plusSeconds(1)));
    assertThat(banking.state(RUN, "pix-banking:other:YQ:Yg:YWJj", NOW)).isEmpty();
    when(charges.atAll(RUN, List.of(CHARGE))).thenReturn(List.of(paid));
    when(reversals.atAll(RUN, List.of(LANDED_AT))).thenReturn(List.of(LANDED));
    assertThat(banking.states(RUN, List.of(CHARGE.encoded(), LANDED_AT.encoded(), "native"), NOW))
        .containsExactly(paid.stateAt(NOW), LANDED.stateAt(NOW));
    when(charges.arrival(RUN, CHARGE)).thenReturn(Optional.of(3L));
    when(reversals.arrival(RUN, LANDED_AT)).thenReturn(Optional.of(4L));
    assertThat(banking.placeOf(RUN, LANDED_AT.encoded()))
        .contains(new ProviderObjectCursor(4L, LANDED_AT.encoded()));
    assertThat(banking.placeOf(RUN, CHARGE.encoded()))
        .contains(new ProviderObjectCursor(3L, CHARGE.encoded()));
    var after = new ProviderObjectCursor(9L, "newer");
    when(charges.newestFirst(RUN, after, 2)).thenReturn(List.of(new ArrivalOf<>(3L, paid)));
    when(reversals.newestFirst(RUN, after, 2)).thenReturn(List.of(new ArrivalOf<>(4L, LANDED)));
    assertThat(banking.newestFirst(RUN, after, 2, NOW))
        .extracting(placed -> placed.at())
        .containsExactly(
            new ProviderObjectCursor(3L, CHARGE.encoded()),
            new ProviderObjectCursor(4L, LANDED_AT.encoded()));
    assertThat(banking.newestFirst(RUN, after, 2, NOW))
        .extracting(placed -> placed.object().providerObjectId())
        .containsExactly(CHARGE.encoded(), LANDED_AT.encoded());
  }

  @Test
  void reset_clears_reversals_before_their_charges_and_counts_them() {
    when(reversals.clear(RUN)).thenReturn(2);
    when(reversals.clearAll()).thenReturn(5);
    when(charges.clear(RUN)).thenReturn(1);
    when(charges.clearAll()).thenReturn(1);
    assertThat(banking.clear(RUN)).isEqualTo(3);
    assertThat(banking.clearAll()).isEqualTo(6);
    var order = inOrder(reversals, charges);
    order.verify(reversals).clear(RUN);
    order.verify(charges).clear(RUN);
    order.verify(reversals).clearAll();
    order.verify(charges).clearAll();
  }

  @Test
  void the_paid_charge_ledger_refunds_each_completed_reversal_at_its_landing_in_order() {
    PixReversal later = reversal("later", "3", NOW.plusSeconds(5));
    PixReversal sameMomentB = reversal("b", "2", NOW.plusSeconds(2));
    PixReversal sameMomentA = reversal("a", "2", NOW.plusSeconds(2));
    PixReversal pending =
        reversal(
            "pending",
            "4",
            PixReversalReason.REFUND,
            null,
            NOW,
            NOW.plusSeconds(60),
            PixReversalStatus.COMPLETED,
            null);
    PixReversal failed =
        reversal(
            "failed",
            "4",
            PixReversalReason.REFUND,
            null,
            NOW,
            NOW,
            PixReversalStatus.FAILED,
            "AM04");
    PixCharge paid = paidCharge(List.of(later, pending, sameMomentB, failed, sameMomentA));
    var state = paid.stateAt(NOW.plusSeconds(10));
    assertThat(state.nativeStatus()).isEqualTo("COMPLETED");
    assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
    assertThat(state.updatedAt()).isEqualTo(NOW.plusSeconds(5));
    assertThat(state.ledger().operations())
        .extracting(
            MonetaryOperation::sequence,
            MonetaryOperation::kind,
            operation -> operation.amount().number().orElseThrow().toPlainString(),
            MonetaryOperation::createdObjectId,
            MonetaryOperation::nativeStatus,
            MonetaryOperation::normalizedStatus,
            MonetaryOperation::at)
        .containsExactly(
            tuple(
                1, OperationKind.CAPTURE, "20", null, "RECEIVED", NormalizedStatus.SUCCEEDED, NOW),
            tuple(
                2,
                OperationKind.REFUND,
                "2",
                sameMomentA.address().encoded(),
                "COMPLETED",
                NormalizedStatus.SUCCEEDED,
                NOW.plusSeconds(2)),
            tuple(
                3,
                OperationKind.REFUND,
                "2",
                sameMomentB.address().encoded(),
                "COMPLETED",
                NormalizedStatus.SUCCEEDED,
                NOW.plusSeconds(2)),
            tuple(
                4,
                OperationKind.REFUND,
                "3",
                later.address().encoded(),
                "COMPLETED",
                NormalizedStatus.SUCCEEDED,
                NOW.plusSeconds(5)));
    assertThat(paid.stateAt(NOW.plusSeconds(1)).normalizedStatus())
        .isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(paid.stateAt(NOW.plusSeconds(1)).updatedAt()).isEqualTo(NOW);
    assertThat(paid.stateAt(NOW.plusSeconds(60)).normalizedStatus())
        .isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
  }

  @Test
  void a_charge_is_refunded_once_completed_reversals_reach_its_amount() {
    PixReversal whole = reversal("all", "20", NOW);
    PixReversal most = reversal("most", "19.99", NOW);
    PixReversal later = reversal("later", "3", NOW.plusSeconds(5));
    assertThat(paidCharge(List.of(whole)).normalizedAt(NOW)).isEqualTo(NormalizedStatus.REFUNDED);
    assertThat(paidCharge(List.of(most)).normalizedAt(NOW))
        .isEqualTo(NormalizedStatus.PARTIALLY_REFUNDED);
    assertThat(paidCharge(List.of()).withReversals(List.of(later)).reversals())
        .containsExactly(later);
  }

  @Test
  void a_schedule_on_a_reversal_address_redelivers_its_event_only_under_its_locked_account() {
    var request =
        new WebhookScheduleRequest(RUN, LANDED_AT.encoded(), null, null, null, ObjectOrigin.UI);
    when(reversals.at(RUN, LANDED_AT)).thenReturn(Optional.of(LANDED));
    assertThatThrownBy(() -> banking.schedule(request, NOW.plusSeconds(1)))
        .isInstanceOf(UnknownProviderObjectException.class)
        .hasMessage("This run holds no Pix Banking charge or reversal under that control address.");
    when(accounts.lock(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    "other", "tenant", "12345678000190", "owner-0001", Set.of())));
    assertThatThrownBy(() -> banking.schedule(request, NOW.plusSeconds(1)))
        .isInstanceOf(UnknownProviderObjectException.class);
    locked();
    when(reversals.event(RUN, LANDED_AT))
        .thenReturn(
            Optional.of(
                new PixReversalCompletedEvent(
                    "event", NOW.plusSeconds(1), "{\"eventId\":\"event\"}")));
    when(subscriptions.find(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    "sub",
                    "tenant",
                    "https://merchant.example/callback",
                    List.of("*"),
                    true,
                    NOW,
                    NOW)));
    var job = mock(WebhookDelivery.class);
    when(job.deliveryId()).thenReturn("job");
    when(job.eventId()).thenReturn("event");
    when(dispatcher.schedule(any())).thenReturn(List.of(job));

    assertThatThrownBy(() -> banking.schedule(request, NOW))
        .isInstanceOf(WebhookNotSchedulableException.class)
        .hasMessage(PixReversalWebhooks.NOT_LANDED);
    assertThat(banking.schedule(request, NOW.plusSeconds(1)))
        .containsExactly(new ScheduledWebhook("job", "event"));
    assertThatThrownBy(
            () ->
                banking.schedule(
                    new WebhookScheduleRequest(
                        RUN, "pix-banking:reversal:x", null, null, null, ObjectOrigin.UI),
                    NOW.plusSeconds(1)))
        .isInstanceOf(UnknownProviderObjectException.class);
  }

  private void locked() {
    when(accounts.lock(RUN, "owner"))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    "bank", "tenant", "12345678000190", "owner-0001", Set.of())));
    when(receipts.balance(any(), any(), any())).thenReturn(BigDecimal.TEN);
  }

  private static PixCharge paidCharge(List<PixReversal> reversals) {
    return new PixCharge(
        RUN,
        CHARGE,
        "TXID",
        "pix-key",
        new BigDecimal("20"),
        60,
        NOW,
        NOW.plusSeconds(60),
        "qr",
        "fp",
        "{}",
        ObjectOrigin.PROVIDER_API,
        RECEIPT,
        reversals);
  }

  private static AutraApiCall call(String method, Map<String, String> query, String body) {
    Map<String, List<String>> parameters = new LinkedHashMap<>();
    query.forEach((name, value) -> parameters.put(name, List.of(value)));
    return AutraApiCall.of(method, AutraPixBanking.REVERSALS_PATH, Map.of(), parameters, body);
  }
}
