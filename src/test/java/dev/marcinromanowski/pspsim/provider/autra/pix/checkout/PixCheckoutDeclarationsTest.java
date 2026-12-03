package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.provider.autra.AutraWiring;
import org.junit.jupiter.api.Test;

class PixCheckoutDeclarationsTest {
  @Test
  void a_pix_and_a_hosted_card_page_are_named_apart_from_each_other_and_from_every_payment() {
    assertThat(PixCheckoutDeclarations.A_PIX_CHECKOUT.asThisProviderNamesIt())
        .isEqualTo("a Pix Checkout payment");
    assertThat(AutraWiring.cardSessionKind().asThisProviderNamesIt())
        .isEqualTo("a hosted card page");
    assertThat(PixCheckoutDeclarations.A_PIX_CHECKOUT).isNotEqualTo(AutraWiring.cardSessionKind());
  }

  @Test
  void what_a_pix_is_says_what_one_of_them_is_and_never_what_state_this_one_is_in() {
    String whatOneIs = PixCheckoutDeclarations.A_PIX_CHECKOUT.whatItIsInItsOwnWords();

    assertThat(whatOneIs)
        .as(
            "a screen prints this sentence under a Pix in every state a Pix can be in, so a"
                + " sentence that reports the state of the one in front of a reader is a falsehood"
                + " on the first one that expired or settled")
        .startsWith("A Pix Checkout payment is ")
        .doesNotContain("waiting for its payer");
    assertThat(whatOneIs)
        .as("autra publishes this in Portuguese, and a tester reading the screen reads English")
        .contains("\"Sem endpoint público de status\"")
        .contains("no public status endpoint");
  }
}
