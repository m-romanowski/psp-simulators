package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeyLifetime;
import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;
import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.MatchFact;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.spi.ThePayerStep;
import dev.marcinromanowski.pspsim.kernel.spi.WhereAFieldsValuesComeFrom;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class PixBankingDeclarationsTest {
  private static final List<String> ACQUIRING = List.of("AUTHORIZER_REJECTED", "CARD_DECLINED");
  private static final TestRunId RUN = TestRunId.of("declarations-unit");
  private static final PixBankingAccounts.Account ACCOUNT =
      new PixBankingAccounts.Account("bank", "tenant", "12345678000190", "owner-0001", Set.of());

  @Test
  void the_facade_exports_banking_operations_and_their_own_failure_policy() {
    assertThat(AutraPixBanking.operations())
        .extracting(ProviderOperation::name)
        .containsExactly(
            "POST /v1/banking/pix/charges/immediate",
            "GET /v1/banking/pix/charges/{id}",
            "POST /autra/pix-banking/pay",
            "POST /v1/banking/pix/reversals");
    for (String charge :
        List.of(
            "POST /v1/banking/pix/charges/immediate",
            "GET /v1/banking/pix/charges/{id}",
            "POST /autra/pix-banking/pay")) {
      assertThat(AutraPixBanking.scenarioFailureCodes(charge, ACQUIRING).shape()).isEqualTo("(?!)");
      assertThat(
              AutraPixBanking.scenarioFailureCodes(charge, ACQUIRING).admits("AUTHORIZER_REJECTED"))
          .isFalse();
    }
    assertThat(
            AutraPixBanking.scenarioFailureCodes("POST /v1/banking/pix/reversals", ACQUIRING)
                .shape())
        .isEqualTo("(?!(?:\\QAUTHORIZER_REJECTED\\E|\\QCARD_DECLINED\\E)$)[A-Z][A-Z0-9_]{0,63}");
  }

  @Test
  void a_reversal_failure_code_is_an_uppercase_word_of_at_most_sixty_four_characters() {
    var codes = AutraPixBanking.scenarioFailureCodes("POST /v1/banking/pix/reversals", ACQUIRING);
    assertThat(List.of("A", "AM04", "REVERSAL_REJECTED", "BACEN_TIMEOUT", "A" + "_".repeat(63)))
        .allSatisfy(code -> assertThat(codes.admits(code)).as(code).isTrue());
    assertThat(List.of("", "am04", "4AM", "_A", "AM-04", "AM 04", "A" + "B".repeat(64)))
        .allSatisfy(code -> assertThat(codes.admits(code)).as(code).isFalse());
    assertThat(codes.describedAs())
        .isEqualTo(
            "an uppercase letter followed by at most 63 uppercase letters, digits or underscores"
                + " that is not one of the codes the acquiring operations decline with, which the"
                + " reversal lands FAILED or REJECTED with as lastError. TERMINAL_FAILURE with"
                + " REVERSAL_REJECTED is the exception. When no other refusal applies, such a rule"
                + " answers HTTP 422 REVERSAL_REJECTED and stores the reversal FAILED and released,"
                + " with lastError \"The reversal was rejected at submission.\" It is never"
                + " debited, holds no money and sends no pix_reversal.completed. A repeat of its"
                + " key that passes validation and names"
                + " the same account answers 200 with that reversal as it stands, unless a rule"
                + " answers instead of the operation or faults its answer. PROCESSING_THEN_TERMINAL"
                + " lands REVERSAL_REJECTED as FAILED after settlesAfterMs, like any other code."
                + " Autra publishes lastError"
                + " as free text with no list of values, so this shape is a simulator decision. A"
                + " rule that fails a reversal names this operation, because a rule naming no"
                + " operation is judged by the acquiring codes, which the reversal never answers");
  }

  @Test
  void a_reversal_failure_code_is_never_one_the_acquiring_operations_decline_with() {
    var codes = AutraPixBanking.scenarioFailureCodes("POST /v1/banking/pix/reversals", ACQUIRING);
    assertThat(codes.admits("AUTHORIZER_REJECTED")).isFalse();
    assertThat(codes.admits("CARD_DECLINED")).isFalse();
    assertThat(codes.admits("AUTHORIZER_REJECTED_TWICE")).isTrue();
    assertThat(codes.admits("CARD")).isTrue();
    assertThat(codes.admits("XAUTHORIZER_REJECTED")).isTrue();
    var quoted =
        AutraPixBanking.scenarioFailureCodes("POST /v1/banking/pix/reversals", List.of("A.B"));
    assertThat(quoted.admits("AXB")).isTrue();
    assertThat(quoted.admits("A")).isTrue();
  }

  @Test
  void the_reversal_post_alone_answers_with_a_processing_state() {
    var states = AutraPixBanking.processingStates();
    assertThat(states.reachedBy("POST /v1/banking/pix/reversals")).isTrue();
    assertThat(AutraPixBanking.operations())
        .extracting(ProviderOperation::name)
        .filteredOn(name -> !name.equals("POST /v1/banking/pix/reversals"))
        .allSatisfy(name -> assertThat(states.reachedBy(name)).as(name).isFalse());
  }

  @Test
  void the_reversal_post_carries_the_charge_post_facts_on_a_story_of_its_own() {
    var reversal = AutraPixBanking.operations().getLast();
    var charge = AutraPixBanking.operations().getFirst();
    assertThat(reversal.carries())
        .containsExactlyInAnyOrder(MatchFact.MERCHANT_ID, MatchFact.AMOUNT, MatchFact.CURRENCY);
    assertThat(reversal.storyKeyLifetime())
        .isEqualTo(StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE);
    assertThat(reversal.storiesKeyedOn())
        .isEqualTo(
            "The Pix Banking reversal scoped by simulator account, banking account and"
                + " businessKey.")
        .isNotEqualTo(charge.storiesKeyedOn());
  }

  @Test
  void an_answer_before_the_operation_leaves_no_originated_object() {
    var delivery =
        ((TransportFault.WithoutTheOperation.Answered)
                new TransportFault.ServerError(502).answeredWithoutTheOperation())
            .delivery();
    assertThat(
            PixBankingDeclarations.outcomeOf(
                AutraOperationResult.answeredInsteadOf("scenario", delivery),
                PixBankingDeclarations.ORIGINATION))
        .isEqualTo(new OriginationOutcome.AnsweredByAScenarioInstead("scenario"));
  }

  @Test
  void a_provider_refusal_keeps_the_banking_body_and_scenario_identifier() {
    var refused = BankingAnswers.noAccount().declinedBy("scenario");
    assertThat(PixBankingDeclarations.outcomeOf(refused, PixBankingDeclarations.ORIGINATION))
        .isInstanceOfSatisfying(
            OriginationOutcome.RefusedByTheProvider.class,
            outcome -> {
              assertThat(outcome.inItsOwnWords())
                  .contains("404", "ACCOUNT_NOT_FOUND", "Account not found.");
              assertThat(outcome.scenarioId()).isEqualTo("scenario");
              assertThat(outcome.providerObjectId()).isNull();
            });
    var naming =
        BankingAnswers.refused(
            422,
            "REVERSAL_REJECTED",
            "The account balance does not cover the reversal amount.",
            RefusalSubject.theObject("pix-banking:reversal:a:b:c"));
    assertThat(
            PixBankingDeclarations.outcomeOf(naming, PixBankingDeclarations.REVERSAL_ORIGINATION))
        .as("a rejection that stored a reversal names it to the surface that started it")
        .isEqualTo(
            new OriginationOutcome.RefusedByTheProvider(
                "Autra Banking answered HTTP 422: {\"errors\":[{\"code\":\"REVERSAL_REJECTED\","
                    + "\"msg\":\"The account balance does not cover the reversal amount.\"}]}",
                null,
                "pix-banking:reversal:a:b:c"));
  }

  @Test
  void a_reversal_is_started_on_the_reversal_post_with_the_fields_its_request_reads() {
    var way = AutraPixBanking.reversalOrigination();
    assertThat(way.name()).isEqualTo("POST /v1/banking/pix/reversals");
    assertThat(way.label()).isEqualTo("Start a Pix Banking reversal");
    assertThat(way.whatItLeavesBehind())
        .isEqualTo(
            "A Pix Banking reversal in BRL on the selected account, returning all or part of a"
                + " payment that account received. When a TERMINAL_FAILURE scenario names"
                + " REVERSAL_REJECTED, or the balance or what remains of that"
                + " payment cannot cover the amount, this simulator rejects the reversal at"
                + " submission: Autra answers 422 REVERSAL_REJECTED and the reversal is stored"
                + " FAILED, holding nothing and never debited. Autra may instead refuse a reversal"
                + " above what remains during processing, which this simulator does not do."
                + " Otherwise Autra"
                + " answers it ACCEPTED, and a later read shows where it lands: COMPLETED at"
                + " acceptance unless a scenario of this test run holds it or refuses it. A"
                + " fixed-success scenario answers it COMPLETED instead, which is its confirmation,"
                + " so no pix_reversal.completed follows. A settling scenario that faults its answer"
                + " reads it FAILED, its outcome not confirmed yet, until it lands COMPLETED, or"
                + " FAILED with the code the scenario names. The"
                + " balance loses the amount at acceptance when an accepted reversal lands"
                + " COMPLETED, holds the amount back until an accepted reversal that lands FAILED"
                + " has landed and then releases it, and is unchanged by a reversal"
                + " that lands REJECTED. Repeating a key a reversal holds, with a request that"
                + " passes validation and names the same account, whatever the rest of it says,"
                + " answers 200 with that reversal as it stands now, unless a rule answers instead"
                + " of the operation or faults its answer, and executes nothing again, so a"
                + " rejected reversal reads FAILED.");
    assertThat(way.thePayerStep())
        .isEqualTo(
            new ThePayerStep.NoPageThisSimulatorServes(
                "Nothing waits for a payer here. Autra returns the money to the payer's bank, so a"
                    + " reversal has no page and no payer step at all."));
    assertThat(way.fields())
        .extracting(field -> field.key() + "=" + field.required())
        .containsExactly(
            "originalEndToEnd=true",
            "amount=true",
            "reason=true",
            "description=false",
            "idempotencyKey=false");
    assertThat(way.field("amount").orElseThrow().example()).isEqualTo("5.00");
    assertThat(way.fields())
        .filteredOn(field -> !field.isHandedBackAfterARefusalNamingAStoredObject())
        .extracting(AFieldATesterFillsIn::key)
        .as(
            "the reversal a rejection stores holds its key, so a form hands back every value but the key")
        .containsExactly("idempotencyKey");
    assertThat(AutraPixBanking.origination().fields())
        .allMatch(AFieldATesterFillsIn::isHandedBackAfterARefusalNamingAStoredObject);
  }

  @Test
  void the_pix_key_suggests_the_keys_this_run_registered_and_still_takes_any_typed_one() {
    AFieldATesterFillsIn pixKey = AutraPixBanking.origination().field("pixKey").orElseThrow();

    assertThat(pixKey.offering())
        .isEqualTo(WhereAFieldsValuesComeFrom.THE_VALUES_THIS_TEST_RUN_HAS_ALREADY_PRODUCED);
    assertThat(pixKey.required()).isTrue();
    assertThat(pixKey.label()).isEqualTo("active EVP key");
    assertThat(pixKey.whatItIsFor())
        .isEqualTo(
            "An EVP key registered on the selected banking account. The values suggested are the"
                + " ACTIVE keys this test run holds on the selected account, and any other key is"
                + " still sent for Autra to judge. Autra refuses one that is not active on the"
                + " account with INVALID_PIX_KEY.");
  }

  @Test
  void the_original_end_to_end_suggests_what_this_run_received_and_still_takes_any_typed_one() {
    AFieldATesterFillsIn original =
        AutraPixBanking.reversalOrigination().field("originalEndToEnd").orElseThrow();

    assertThat(original.offering())
        .isEqualTo(WhereAFieldsValuesComeFrom.THE_VALUES_THIS_TEST_RUN_HAS_ALREADY_PRODUCED);
    assertThat(original.thisSimulatorIsTheOneThatConsumesTheValue())
        .as("a box the core fills from a list would make ORIGINAL_NOT_FOUND unreachable")
        .isFalse();
    assertThat(original.whatItIsFor())
        .isEqualTo(
            "The endToEnd of a payment the selected banking account received. The values"
                + " suggested are the paid charges this test run holds on the selected account, and"
                + " any other endToEnd is still sent for Autra to judge. Autra refuses one the"
                + " account did not receive with ORIGINAL_NOT_FOUND.");
    assertThat(AutraPixBanking.suggestsThePaymentsReceivedFor("originalEndToEnd")).isTrue();
    assertThat(AutraPixBanking.suggestsThePaymentsReceivedFor("paymentId")).isFalse();
    assertThat(AutraPixBanking.suggestsThePaymentsReceivedFor("endToEnd")).isFalse();
  }

  @Test
  void a_received_payment_is_suggested_by_its_end_to_end_beside_its_amount_account_and_tx_id() {
    PixCharge paid = aCharge("charge-1", "TXIDPAID000000000000000001", "E2EPAID");
    PixCharge unpaid = aCharge("charge-2", "TXIDOPEN000000000000000002", null);

    assertThat(PixBankingDeclarations.thePaymentsReceived(List.of(paid, unpaid)))
        .as("a charge nobody paid has no endToEnd a reversal could name")
        .containsExactly(
            new AValueAFieldOffers(
                "E2EPAID", "20.00 BRL received by bank, txId TXIDPAID000000000000000001"));
    assertThat(PixBankingDeclarations.thePaymentsReceived(List.of())).isEmpty();
  }

  @Test
  void the_reason_suggests_every_published_reason_with_its_dock_code() {
    AFieldATesterFillsIn reason =
        AutraPixBanking.reversalOrigination().field("reason").orElseThrow();
    assertThat(reason.choices())
        .containsExactly(
            new AValueAFieldOffers("REFUND", "dockReasonCode MD06"),
            new AValueAFieldOffers("WITHDRAW_ERROR", "dockReasonCode SL02"),
            new AValueAFieldOffers("MED_OPERATIONAL", "dockReasonCode BE08"),
            new AValueAFieldOffers("MED_FRAUD", "dockReasonCode FR01"));
    assertThat(reason.offering())
        .isEqualTo(WhereAFieldsValuesComeFrom.THE_VALUES_THE_PROVIDER_DECLARES);
  }

  @Test
  void both_banking_ways_are_this_facades_own_and_no_other_way_is() {
    assertThat(AutraPixBanking.originates("POST /v1/banking/pix/charges/immediate")).isTrue();
    assertThat(AutraPixBanking.originates("POST /v1/banking/pix/reversals")).isTrue();
    assertThat(AutraPixBanking.originates("POST /v1/acquiring/pix/checkout")).isFalse();
    assertThat(AutraPixBanking.originates("POST /v1/banking/pix/reversals ")).isFalse();
    assertThat(AutraPixBanking.originates("")).isFalse();
  }

  @Test
  void a_request_names_the_way_it_was_started_by() {
    assertThat(PixBankingDeclarations.wayOf(asked("POST /v1/banking/pix/reversals", Map.of())))
        .isEqualTo(AutraPixBanking.reversalOrigination());
    assertThat(
            PixBankingDeclarations.wayOf(asked("POST /v1/banking/pix/charges/immediate", Map.of())))
        .isEqualTo(AutraPixBanking.origination());
  }

  @Test
  void a_way_this_facade_does_not_declare_is_refused_rather_than_started_as_a_charge() {
    assertThatThrownBy(
            () -> PixBankingDeclarations.wayOf(asked("POST /v1/acquiring/pix/checkout", Map.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "Pix Banking declares no way of starting named POST /v1/acquiring/pix/checkout");
    assertThatThrownBy(
            () ->
                PixBankingDeclarations.wayOf(
                    asked("POST /v1/banking/pix/reversals/extra", Map.of())))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void a_reversal_start_becomes_the_reversal_post_for_the_configured_banking_account() {
    Map<String, String> values = new LinkedHashMap<>();
    values.put("idempotencyKey", "refund-1");
    values.put("description", "Pedido 7");
    values.put("reason", "MED_FRAUD");
    values.put("amount", "5.50");
    values.put("originalEndToEnd", "E2E");

    AutraApiCall call =
        PixBankingDeclarations.reversalCallOf(
            asked("POST /v1/banking/pix/reversals", values), ACCOUNT);

    assertThat(call.method()).isEqualTo("POST");
    assertThat(call.path()).isEqualTo("/v1/banking/pix/reversals");
    assertThat(call.headers()).isEmpty();
    assertThat(call.rawBody())
        .isEqualTo(
            "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":5.50,"
                + "\"reason\":\"MED_FRAUD\",\"description\":\"Pedido 7\","
                + "\"idempotencyKey\":\"refund-1\"}");
  }

  @Test
  void a_reversal_start_without_its_optional_fields_sends_neither_and_keeps_an_unreadable_amount() {
    AutraApiCall call =
        PixBankingDeclarations.reversalCallOf(
            asked(
                "POST /v1/banking/pix/reversals",
                Map.of("originalEndToEnd", "E2E", "amount", "abc", "reason", "REFUND")),
            ACCOUNT);

    assertThat(call.rawBody())
        .isEqualTo(
            "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"E2E\",\"amount\":\"abc\","
                + "\"reason\":\"REFUND\"}");
    assertThat(
            PixBankingDeclarations.reversalCallOf(
                    asked("POST /v1/banking/pix/reversals", Map.of()), ACCOUNT)
                .rawBody())
        .isEqualTo(
            "{\"accountUuid\":\"bank\",\"originalEndToEnd\":\"\",\"amount\":\"\","
                + "\"reason\":\"\"}");
  }

  @Test
  void a_started_object_is_described_by_the_way_that_started_it() {
    var accepted =
        AutraOperationResult.succeeded(
            "pix-banking:reversal:x", AutraBody.of(200, AutraJson.object(Map.of())));

    assertThat(PixBankingDeclarations.outcomeOf(accepted, AutraPixBanking.reversalOrigination()))
        .isEqualTo(
            new OriginationOutcome.Originated(
                "pix-banking:reversal:x",
                AutraPixBanking.reversalOrigination().whatItLeavesBehind(),
                null));
    assertThat(PixBankingDeclarations.outcomeOf(accepted, AutraPixBanking.origination()))
        .isEqualTo(
            new OriginationOutcome.Originated(
                "pix-banking:reversal:x",
                AutraPixBanking.origination().whatItLeavesBehind(),
                null));
  }

  private static PixCharge aCharge(String id, String txId, @Nullable String endToEnd) {
    Instant paidAt = Instant.parse("2026-12-04T10:00:00Z");
    return new PixCharge(
        RUN,
        new PixChargeAddress("owner", "bank", id),
        txId,
        "pix-key",
        new BigDecimal("20.00"),
        60,
        paidAt,
        paidAt.plusSeconds(60),
        "qr",
        "fp",
        "{}",
        ObjectOrigin.PROVIDER_API,
        endToEnd == null
            ? null
            : new PixReceipt(
                endToEnd, paidAt, "event", "tenant", AutraJson.empty(), ObjectOrigin.UI),
        List.of());
  }

  private static OriginationRequest asked(String startedAs, Map<String, String> values) {
    return OriginationRequest.of(RUN, "owner", startedAs, values, ObjectOrigin.UI);
  }
}
