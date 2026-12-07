package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeyLifetime;
import dev.marcinromanowski.pspsim.kernel.spi.MatchFact;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class PixBankingDeclarationsTest {
  private static final List<String> ACQUIRING = List.of("AUTHORIZER_REJECTED", "CARD_DECLINED");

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
    assertThat(List.of("A", "AM04", "BACEN_TIMEOUT", "A" + "_".repeat(63)))
        .allSatisfy(code -> assertThat(codes.admits(code)).as(code).isTrue());
    assertThat(List.of("", "am04", "4AM", "_A", "AM-04", "AM 04", "A" + "B".repeat(64)))
        .allSatisfy(code -> assertThat(codes.admits(code)).as(code).isFalse());
    assertThat(codes.describedAs())
        .isEqualTo(
            "an uppercase letter followed by at most 63 uppercase letters, digits or underscores"
                + " that is not one of the codes the acquiring operations decline with, which the"
                + " reversal lands FAILED or REJECTED with as lastError. Autra publishes lastError"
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
                AutraOperationResult.answeredInsteadOf("scenario", delivery)))
        .isEqualTo(new OriginationOutcome.AnsweredByAScenarioInstead("scenario"));
  }

  @Test
  void a_provider_refusal_keeps_the_banking_body_and_scenario_identifier() {
    var refused = BankingAnswers.noAccount().declinedBy("scenario");
    assertThat(PixBankingDeclarations.outcomeOf(refused))
        .isInstanceOfSatisfying(
            OriginationOutcome.RefusedByTheProvider.class,
            outcome -> {
              assertThat(outcome.inItsOwnWords())
                  .contains("404", "ACCOUNT_NOT_FOUND", "Account not found.");
              assertThat(outcome.scenarioId()).isEqualTo("scenario");
            });
  }
}
