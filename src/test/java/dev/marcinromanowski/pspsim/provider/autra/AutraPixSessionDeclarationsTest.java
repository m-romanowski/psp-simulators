package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.AutraPixCheckout;
import org.junit.jupiter.api.Test;

class AutraPixSessionDeclarationsTest {
  private static final String DOCUMENT = "25055662000190";

  @Test
  void the_two_session_kinds_name_two_operations_two_story_key_spaces_and_one_code() {
    assertThat(AutraSessionKind.CARD.operation()).isEqualTo(AutraOperations.INITIALIZE);
    assertThat(AutraSessionKind.PIX.operation())
        .isEqualTo(AutraPixCheckout.initializeOperation().name());
    assertThat(AutraSessionKind.CARD.storyKeyOf(DOCUMENT))
        .isEqualTo(AutraStoryKey.ofSession(DOCUMENT))
        .isNotEqualTo(AutraSessionKind.PIX.storyKeyOf(DOCUMENT));
    assertThat(AutraSessionKind.PIX.storyKeyOf(DOCUMENT))
        .isEqualTo(AutraStoryKey.ofPixSession(DOCUMENT));
    assertThat(AutraSessionKind.CARD.answersWithACode()).isFalse();
    assertThat(AutraSessionKind.PIX.answersWithACode()).isTrue();
  }

  @Test
  void the_retry_plan_this_provider_declares_is_the_sixteen_attempts_autra_publishes() {
    assertThat(AutraSettings.thePublishedPlan())
        .isEqualTo(
            "PT0S,PT1M,PT1M,PT1M,PT1M,PT1M,PT1M,PT1M,PT1M,PT1M,PT1M,"
                + "PT10M,PT10M,PT10M,PT10M,PT10M");
    assertThat(AutraSettings.thePublishedPlan().split(",", -1))
        .hasSize(AutraSettings.PUBLISHED_ATTEMPTS);
  }

  @Test
  void only_a_two_hundred_class_answer_counts_a_delivery_of_this_provider_as_made() {
    assertThat(AutraCallbackAcknowledgement.wasDelivered(200)).isTrue();
    assertThat(AutraCallbackAcknowledgement.wasDelivered(299)).isTrue();
    assertThat(AutraCallbackAcknowledgement.wasDelivered(199)).isFalse();
    assertThat(AutraCallbackAcknowledgement.wasDelivered(300)).isFalse();
  }
}
