package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import org.junit.jupiter.api.Test;

class AutraAcquiringOutcomesTest {

  @Test
  void a_refusal_naming_the_declined_payment_hands_that_id_to_the_start_row() {
    OriginationOutcome refused =
        AutraAcquiringOutcomes.outcomeOf(
            AutraOperationResult.failed(
                RefusalSubject.theObject("payment-1"), AutraBody.of(200, AutraJson.empty())),
            () -> "nothing");

    assertThat(refused)
        .isEqualTo(
            new OriginationOutcome.RefusedByTheProvider(
                "provider autra answered HTTP 200 with errors[].code= and msg=",
                null,
                "payment-1"));
  }

  @Test
  void a_refusal_naming_no_object_hands_none_to_the_start_row() {
    OriginationOutcome refused =
        AutraAcquiringOutcomes.outcomeOf(
            AutraOperationResult.failed(
                RefusalSubject.noObjectWasNamed("declined at 422"),
                AutraBody.of(422, AutraJson.empty())),
            () -> "nothing");

    assertThat(((OriginationOutcome.RefusedByTheProvider) refused).providerObjectId()).isNull();
  }
}
