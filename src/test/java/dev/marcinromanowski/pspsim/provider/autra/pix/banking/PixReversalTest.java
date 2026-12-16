package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.CHARGE;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.spi.HostedSessionFacts;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class PixReversalTest {
  private static final PixReversal LANDING_LATER =
      reversal(
          "rev",
          "5.50",
          PixReversalReason.MED_FRAUD,
          "fraud",
          NOW,
          NOW.plusSeconds(10),
          PixReversalStatus.COMPLETED,
          null);

  @Test
  void the_status_is_accepted_before_landing_and_the_landing_status_from_then_on() {
    assertThat(LANDING_LATER.statusAt(NOW)).isEqualTo(PixReversalStatus.ACCEPTED);
    assertThat(LANDING_LATER.statusAt(NOW.plusSeconds(10).minusNanos(1)))
        .isEqualTo(PixReversalStatus.ACCEPTED);
    assertThat(LANDING_LATER.statusAt(NOW.plusSeconds(10))).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(LANDING_LATER.completedBy(NOW)).isFalse();
    assertThat(LANDING_LATER.completedBy(NOW.plusSeconds(10))).isTrue();
    PixReversal failed =
        reversal(
            "f", "1", PixReversalReason.REFUND, null, NOW, NOW, PixReversalStatus.FAILED, "AM04");
    assertThat(failed.statusAt(NOW)).isEqualTo(PixReversalStatus.FAILED);
    assertThat(failed.completedBy(NOW)).isFalse();
  }

  @Test
  void the_body_keeps_the_published_field_order_and_adds_completed_at_only_once_completed() {
    assertThat(AutraJsonWriter.toText(LANDING_LATER.answeredJson()))
        .isEqualTo(
            "{\"id\":\"rev\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-rev\",\"amount\":5.50,\"currency\":\"BRL\","
                + "\"reason\":\"MED_FRAUD\",\"dockReasonCode\":\"FR01\",\"status\":\"ACCEPTED\","
                + "\"description\":\"fraud\",\"createdAt\":\"2026-12-04T10:00:00Z\"}");
    assertThat(AutraJsonWriter.toText(LANDING_LATER.jsonAt(NOW)))
        .isEqualTo(AutraJsonWriter.toText(LANDING_LATER.answeredJson()));
    assertThat(AutraJsonWriter.toText(LANDING_LATER.jsonAt(NOW.plusSeconds(10))))
        .isEqualTo(
            "{\"id\":\"rev\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-rev\",\"amount\":5.50,\"currency\":\"BRL\","
                + "\"reason\":\"MED_FRAUD\",\"dockReasonCode\":\"FR01\",\"status\":\"COMPLETED\","
                + "\"description\":\"fraud\",\"createdAt\":\"2026-12-04T10:00:00Z\","
                + "\"completedAt\":\"2026-12-04T10:00:10Z\"}");
    PixReversal plain = reversal("plain", "1E+1", NOW);
    assertThat(AutraJsonWriter.toText(plain.jsonAt(NOW)))
        .contains("\"amount\":10,")
        .doesNotContain("description");
  }

  @Test
  void a_reversal_answered_completed_answers_its_post_completed_and_debits_like_any_completion() {
    PixReversal answered = ReversalFixtures.answeredCompleted("now", "5.50", NOW);
    assertThat(AutraJsonWriter.toText(answered.answeredJson()))
        .isEqualTo(
            "{\"id\":\"now\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-now\",\"amount\":5.50,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                + "\"completedAt\":\"2026-12-04T10:00:00Z\"}");
    assertThat(AutraJsonWriter.toText(answered.jsonAt(NOW)))
        .isEqualTo(AutraJsonWriter.toText(answered.answeredJson()));
    assertThat(answered.debitsTheStoredBalance()).isTrue();
    assertThat(answered.heldFromTheBalanceAt(NOW)).isFalse();
    assertThat(answered.holdsTheOriginalAt(NOW)).isTrue();
    assertThat(answered.stateAt(NOW).normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(
            AutraJsonWriter.toText(
                reversal(
                        "plain",
                        "5.50",
                        PixReversalReason.REFUND,
                        null,
                        NOW,
                        NOW,
                        PixReversalStatus.COMPLETED,
                        null)
                    .answeredJson()))
        .contains("\"status\":\"ACCEPTED\"")
        .doesNotContain("completedAt");
  }

  @Test
  void an_unconfirmed_reversal_reads_failed_at_its_acceptance_until_it_lands_completed() {
    PixReversal unconfirmed = ReversalFixtures.unconfirmed("lost", "15", NOW, NOW.plusSeconds(30));
    String interim =
        "{\"id\":\"lost\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
            + "\"businessKey\":\"key-lost\",\"amount\":15,\"currency\":\"BRL\","
            + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\","
            + "\"lastError\":\"The outcome of this reversal is not confirmed yet.\","
            + "\"createdAt\":\"2026-12-04T10:00:00Z\",\"failedAt\":\"2026-12-04T10:00:00Z\"}";

    assertThat(AutraJsonWriter.toText(unconfirmed.answeredJson()))
        .as("the POST answers what it always answers, never FAILED")
        .isEqualTo(
            "{\"id\":\"lost\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-lost\",\"amount\":15,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\"}");
    assertThat(AutraJsonWriter.toText(unconfirmed.jsonAt(NOW))).isEqualTo(interim);
    assertThat(AutraJsonWriter.toText(unconfirmed.jsonAt(NOW.plusSeconds(30).minusNanos(1))))
        .isEqualTo(interim);
    assertThat(AutraJsonWriter.toText(unconfirmed.jsonAt(NOW.plusSeconds(30))))
        .isEqualTo(
            "{\"id\":\"lost\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-lost\",\"amount\":15,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"COMPLETED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                + "\"completedAt\":\"2026-12-04T10:00:30Z\"}");
    assertThat(unconfirmed.statusAt(NOW.minusSeconds(1))).isEqualTo(PixReversalStatus.FAILED);
    assertThat(unconfirmed.statusAt(NOW.plusSeconds(30).minusNanos(1)))
        .isEqualTo(PixReversalStatus.FAILED);
    assertThat(unconfirmed.statusAt(NOW.plusSeconds(30))).isEqualTo(PixReversalStatus.COMPLETED);
    assertThat(unconfirmed.completedBy(NOW)).isFalse();
    assertThat(unconfirmed.completedBy(NOW.plusSeconds(30))).isTrue();
  }

  @Test
  void an_unconfirmed_reversal_is_debited_at_acceptance_and_holds_the_original_throughout() {
    PixReversal unconfirmed = ReversalFixtures.unconfirmed("lost", "15", NOW, NOW.plusSeconds(30));

    assertThat(unconfirmed.debitsTheStoredBalance()).isTrue();
    for (var at : List.of(NOW.minusSeconds(1), NOW, NOW.plusSeconds(30), NOW.plusSeconds(90))) {
      assertThat(unconfirmed.holdsTheOriginalAt(at)).as(at.toString()).isTrue();
      assertThat(unconfirmed.heldFromTheBalanceAt(at)).as(at.toString()).isFalse();
    }
    assertThat(ReversalFixtures.released(unconfirmed).holdsTheOriginalAt(NOW)).isFalse();
  }

  @Test
  void an_unconfirmed_state_is_a_kernel_failure_updated_at_acceptance_until_it_lands() {
    PixReversal unconfirmed = ReversalFixtures.unconfirmed("lost", "15", NOW, NOW.plusSeconds(30));

    var interim = unconfirmed.stateAt(NOW.plusSeconds(10));
    assertThat(interim.nativeStatus()).isEqualTo("FAILED");
    assertThat(interim.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
    assertThat(interim.updatedAt()).isEqualTo(NOW);
    assertThat(List.copyOf(interim.relatedObjects().entrySet()))
        .extracting(entry -> entry.getKey() + "=" + entry.getValue())
        .endsWith(
            "createdAt=2026-12-04T10:00:00Z",
            "lastError=The outcome of this reversal is not confirmed yet.");
    var landed = unconfirmed.stateAt(NOW.plusSeconds(30));
    assertThat(landed.nativeStatus()).isEqualTo("COMPLETED");
    assertThat(landed.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(landed.updatedAt()).isEqualTo(NOW.plusSeconds(30));
    assertThat(landed.relatedObjects()).doesNotContainKey("lastError");
  }

  @Test
  void an_unconfirmed_failure_reads_failed_not_confirmed_until_it_lands_failed_with_its_code() {
    PixReversal unconfirmed =
        ReversalFixtures.unconfirmedFailure("lost", "15", NOW, NOW.plusSeconds(30), "AM04");
    String interim =
        "{\"id\":\"lost\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
            + "\"businessKey\":\"key-lost\",\"amount\":15,\"currency\":\"BRL\","
            + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\","
            + "\"lastError\":\"The outcome of this reversal is not confirmed yet.\","
            + "\"createdAt\":\"2026-12-04T10:00:00Z\",\"failedAt\":\"2026-12-04T10:00:00Z\"}";

    assertThat(AutraJsonWriter.toText(unconfirmed.answeredJson()))
        .as("the POST answers what it always answers, never FAILED")
        .isEqualTo(
            "{\"id\":\"lost\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-lost\",\"amount\":15,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"ACCEPTED\","
                + "\"createdAt\":\"2026-12-04T10:00:00Z\"}");
    assertThat(AutraJsonWriter.toText(unconfirmed.jsonAt(NOW))).isEqualTo(interim);
    assertThat(AutraJsonWriter.toText(unconfirmed.jsonAt(NOW.plusSeconds(30).minusNanos(1))))
        .isEqualTo(interim);
    assertThat(AutraJsonWriter.toText(unconfirmed.jsonAt(NOW.plusSeconds(30))))
        .isEqualTo(
            "{\"id\":\"lost\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                + "\"businessKey\":\"key-lost\",\"amount\":15,\"currency\":\"BRL\","
                + "\"reason\":\"REFUND\",\"dockReasonCode\":\"MD06\",\"status\":\"FAILED\","
                + "\"lastError\":\"AM04\",\"createdAt\":\"2026-12-04T10:00:00Z\","
                + "\"failedAt\":\"2026-12-04T10:00:30Z\"}");
    assertThat(unconfirmed.statusAt(NOW.minusSeconds(1))).isEqualTo(PixReversalStatus.FAILED);
    assertThat(unconfirmed.statusAt(NOW.plusSeconds(30))).isEqualTo(PixReversalStatus.FAILED);
    assertThat(unconfirmed.completedBy(NOW.plusSeconds(30))).isFalse();
  }

  @Test
  void an_unconfirmed_failure_holds_its_amount_from_the_balance_and_the_original_until_it_lands() {
    PixReversal unconfirmed =
        ReversalFixtures.unconfirmedFailure("lost", "15", NOW, NOW.plusSeconds(30), "AM04");

    assertThat(unconfirmed.debitsTheStoredBalance()).isFalse();
    for (var at : List.of(NOW.minusSeconds(1), NOW, NOW.plusSeconds(30).minusNanos(1))) {
      assertThat(unconfirmed.holdsTheOriginalAt(at)).as(at.toString()).isTrue();
      assertThat(unconfirmed.heldFromTheBalanceAt(at)).as(at.toString()).isTrue();
    }
    for (var at : List.of(NOW.plusSeconds(30), NOW.plusSeconds(90))) {
      assertThat(unconfirmed.holdsTheOriginalAt(at)).as(at.toString()).isFalse();
      assertThat(unconfirmed.heldFromTheBalanceAt(at)).as(at.toString()).isFalse();
    }
    assertThat(ReversalFixtures.released(unconfirmed).heldFromTheBalanceAt(NOW)).isFalse();
  }

  @Test
  void an_unconfirmed_failure_state_is_a_kernel_failure_naming_its_code_once_it_lands() {
    PixReversal unconfirmed =
        ReversalFixtures.unconfirmedFailure("lost", "15", NOW, NOW.plusSeconds(30), "AM04");

    var interim = unconfirmed.stateAt(NOW.plusSeconds(10));
    assertThat(interim.nativeStatus()).isEqualTo("FAILED");
    assertThat(interim.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
    assertThat(interim.updatedAt()).isEqualTo(NOW);
    assertThat(interim.relatedObjects())
        .containsEntry("lastError", "The outcome of this reversal is not confirmed yet.");
    var landed = unconfirmed.stateAt(NOW.plusSeconds(30));
    assertThat(landed.nativeStatus()).isEqualTo("FAILED");
    assertThat(landed.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
    assertThat(landed.updatedAt()).isEqualTo(NOW.plusSeconds(30));
    assertThat(landed.relatedObjects()).containsEntry("lastError", "AM04");
  }

  @Test
  void a_failed_or_rejected_body_adds_last_error_before_created_at_and_failed_at_last() {
    for (PixReversalStatus landed : List.of(PixReversalStatus.FAILED, PixReversalStatus.REJECTED)) {
      PixReversal failing =
          reversal(
              "rev",
              "5.50",
              PixReversalReason.MED_FRAUD,
              "fraud",
              NOW,
              NOW.plusSeconds(10),
              landed,
              "AM04");
      assertThat(AutraJsonWriter.toText(failing.jsonAt(NOW.plusSeconds(10).minusNanos(1))))
          .isEqualTo(AutraJsonWriter.toText(failing.answeredJson()))
          .doesNotContain("lastError", "failedAt");
      assertThat(AutraJsonWriter.toText(failing.jsonAt(NOW.plusSeconds(10))))
          .isEqualTo(
              "{\"id\":\"rev\",\"accountUuid\":\"bank\",\"originalBusinessKey\":\"TXID\","
                  + "\"businessKey\":\"key-rev\",\"amount\":5.50,\"currency\":\"BRL\","
                  + "\"reason\":\"MED_FRAUD\",\"dockReasonCode\":\"FR01\",\"status\":\""
                  + landed.name()
                  + "\",\"description\":\"fraud\",\"lastError\":\"AM04\","
                  + "\"createdAt\":\"2026-12-04T10:00:00Z\","
                  + "\"failedAt\":\"2026-12-04T10:00:10Z\"}");
    }
  }

  @Test
  void a_reversal_created_released_is_stored_released_at_its_creation_and_any_other_unreleased() {
    PixReversal rejected =
        ReversalFixtures.released(
            reversal(
                "f",
                "1",
                PixReversalReason.REFUND,
                null,
                NOW,
                NOW,
                PixReversalStatus.FAILED,
                "The account balance does not cover the reversal amount."));
    assertThat(rejected.releasedAtCreation())
        .isEqualTo(OffsetDateTime.parse("2026-12-04T10:00:00Z"));
    assertThat(
            reversal(
                    "f",
                    "1",
                    PixReversalReason.REFUND,
                    null,
                    NOW,
                    NOW.plusSeconds(10),
                    PixReversalStatus.FAILED,
                    "AM04")
                .releasedAtCreation())
        .isNull();
  }

  @Test
  void only_a_reversal_bound_to_complete_debits_the_stored_balance() {
    assertThat(LANDING_LATER.debitsTheStoredBalance()).isTrue();
    for (PixReversalStatus landed : List.of(PixReversalStatus.FAILED, PixReversalStatus.REJECTED)) {
      assertThat(
              reversal("f", "1", PixReversalReason.REFUND, null, NOW, NOW, landed, "AM04")
                  .debitsTheStoredBalance())
          .isFalse();
    }
  }

  @Test
  void a_reversal_bound_to_fail_holds_its_amount_from_the_balance_only_until_it_lands() {
    assertThat(LANDING_LATER.heldFromTheBalanceAt(NOW)).isFalse();
    for (PixReversalStatus landed : List.of(PixReversalStatus.FAILED, PixReversalStatus.REJECTED)) {
      PixReversal failing =
          reversal(
              "f", "1", PixReversalReason.REFUND, null, NOW, NOW.plusSeconds(10), landed, "AM04");
      assertThat(failing.heldFromTheBalanceAt(NOW)).isTrue();
      assertThat(failing.heldFromTheBalanceAt(NOW.plusSeconds(10).minusNanos(1))).isTrue();
      assertThat(failing.heldFromTheBalanceAt(NOW.plusSeconds(10))).isFalse();
    }
  }

  @Test
  void a_released_failure_holds_neither_the_original_nor_the_balance_even_read_before_landing() {
    for (PixReversalStatus landed : List.of(PixReversalStatus.FAILED, PixReversalStatus.REJECTED)) {
      PixReversal failing =
          reversal(
              "f", "1", PixReversalReason.REFUND, null, NOW, NOW.plusSeconds(10), landed, "AM04");
      PixReversal released = ReversalFixtures.released(failing);
      assertThat(failing.released()).isFalse();
      assertThat(failing.holdsTheOriginalAt(NOW)).isTrue();
      assertThat(failing.holdsTheOriginalAt(NOW.plusSeconds(10))).isFalse();
      assertThat(released.statusAt(NOW)).isEqualTo(PixReversalStatus.ACCEPTED);
      assertThat(released.holdsTheOriginalAt(NOW)).isFalse();
      assertThat(released.heldFromTheBalanceAt(NOW)).isFalse();
    }
    assertThat(LANDING_LATER.holdsTheOriginalAt(NOW)).isTrue();
    assertThat(LANDING_LATER.holdsTheOriginalAt(NOW.plusSeconds(10))).isTrue();
  }

  @Test
  void only_failed_and_rejected_statuses_are_failures() {
    assertThat(List.of(PixReversalStatus.values()))
        .filteredOn(PixReversalStatus::failed)
        .containsExactly(PixReversalStatus.FAILED, PixReversalStatus.REJECTED);
  }

  @Test
  void a_failed_state_is_a_kernel_failure_updated_at_its_landing() {
    var failed =
        reversal(
                "f",
                "1",
                PixReversalReason.REFUND,
                null,
                NOW,
                NOW.plusSeconds(10),
                PixReversalStatus.REJECTED,
                "AM04")
            .stateAt(NOW.plusSeconds(10));
    assertThat(failed.nativeStatus()).isEqualTo("REJECTED");
    assertThat(failed.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
    assertThat(failed.updatedAt()).isEqualTo(NOW.plusSeconds(10));
  }

  @Test
  void the_state_names_the_reversal_its_original_charge_and_its_kernel_status() {
    var accepted = LANDING_LATER.stateAt(NOW);
    assertThat(accepted.providerObjectId())
        .isEqualTo(new PixReversalAddress("owner", "bank", "rev").encoded());
    assertThat(accepted.kind().asThisProviderNamesIt()).isEqualTo("a Pix Banking reversal");
    assertThat(accepted.nativeStatus()).isEqualTo("ACCEPTED");
    assertThat(accepted.normalizedStatus()).isEqualTo(NormalizedStatus.PROCESSING);
    assertThat(accepted.updatedAt()).isEqualTo(NOW);
    assertThat(accepted.amount().number()).contains(new BigDecimal("5.50"));
    assertThat(accepted.currency()).isEqualTo("BRL");
    assertThat(accepted.ledger().operations()).isEmpty();
    assertThat(accepted.refundsAccepted()).isFalse();
    assertThat(accepted.capturesAccepted()).isFalse();
    assertThat(accepted.authorizationOpen()).isFalse();
    assertThat(accepted.origin()).isEqualTo(ObjectOrigin.PROVIDER_API);
    assertThat(accepted.hostedSession())
        .isInstanceOf(HostedSessionFacts.NotAnObjectAPayerFinishes.class);
    assertThat(List.copyOf(accepted.relatedObjects().entrySet()))
        .extracting(entry -> entry.getKey() + "=" + entry.getValue())
        .containsExactly(
            "accountId=owner",
            "accountUuid=bank",
            "reversalId=rev",
            "businessKey=key-rev",
            "endToEnd=E00000000202612041000REVREV",
            "originalCharge=" + CHARGE.encoded(),
            "originalBusinessKey=TXID",
            "originalEndToEnd=E2E",
            "reason=MED_FRAUD",
            "createdAt=2026-12-04T10:00:00Z");
    var completed = LANDING_LATER.stateAt(NOW.plusSeconds(10));
    assertThat(completed.nativeStatus()).isEqualTo("COMPLETED");
    assertThat(completed.normalizedStatus()).isEqualTo(NormalizedStatus.SUCCEEDED);
    assertThat(completed.updatedAt()).isEqualTo(NOW.plusSeconds(10));
  }

  @Test
  void the_state_names_the_last_error_only_once_the_reversal_has_failed_by_the_run_clock() {
    for (PixReversalStatus landed : List.of(PixReversalStatus.FAILED, PixReversalStatus.REJECTED)) {
      PixReversal failing =
          reversal(
              "rev",
              "5.50",
              PixReversalReason.REFUND,
              null,
              NOW,
              NOW.plusSeconds(10),
              landed,
              "AM04");
      assertThat(failing.stateAt(NOW.plusSeconds(10).minusNanos(1)).relatedObjects())
          .as(landed.name())
          .doesNotContainKey("lastError")
          .containsEntry("reason", "REFUND")
          .containsEntry("createdAt", "2026-12-04T10:00:00Z");
      assertThat(List.copyOf(failing.stateAt(NOW.plusSeconds(10)).relatedObjects().entrySet()))
          .as(landed.name())
          .extracting(entry -> entry.getKey() + "=" + entry.getValue())
          .endsWith("reason=REFUND", "createdAt=2026-12-04T10:00:00Z", "lastError=AM04");
    }
    assertThat(LANDING_LATER.stateAt(NOW.plusSeconds(10)).relatedObjects())
        .doesNotContainKey("lastError");
  }

  @Test
  void a_reversal_address_is_canonical_and_distinct_from_a_charge_address() {
    PixReversalAddress address = new PixReversalAddress("a", "b", "abc");
    assertThat(address.encoded()).isEqualTo("pix-banking:reversal:YQ:Yg:YWJj");
    assertThat(PixReversalAddress.decoded(address.encoded())).contains(address);
    assertThat(PixReversalAddress.decoded("pix-banking:charge:YQ:Yg:YWJj")).isEmpty();
    assertThat(PixChargeAddress.decoded(address.encoded())).isEmpty();
    assertThat(PixReversalAddress.decoded("pix-banking:reversal:YQ==:Yg:YWJj")).isEmpty();
    assertThat(AutraPixBanking.ownsAddress(address.encoded())).isTrue();
  }
}
