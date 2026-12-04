package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import org.junit.jupiter.api.Test;

class PixBankingDeclarationsTest {
  @Test
  void the_facade_exports_banking_operations_and_their_own_failure_policy() {
    assertThat(AutraPixBanking.operations())
        .extracting(ProviderOperation::name)
        .containsExactly(
            "POST /v1/banking/pix/charges/immediate",
            "GET /v1/banking/pix/charges/{id}",
            "POST /autra/pix-banking/pay");
    assertThat(AutraPixBanking.scenarioFailureCodes()).isNotNull();
    assertThat(AutraPixBanking.scenarioFailureCodes().admits("AUTHORIZER_REJECTED")).isFalse();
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
