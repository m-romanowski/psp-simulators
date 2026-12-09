package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnObjectIdHoldingANulTest {

  private static final TestRunId RUN = TestRunId.of("an-object-id-holding-a-nul");

  private static final String NUL = String.valueOf((char) 0);

  private static final List<String> HOLDING_A_NUL = List.of(NUL, "pay" + NUL + "_1", "pay_1" + NUL);

  @Test
  void an_action_on_an_object_id_holding_a_nul_finds_no_object_and_no_provider_acts() {
    ProviderDouble module = new ProviderDouble().holding("pay_1");

    for (String id : HOLDING_A_NUL) {
      assertThat(
              ObjectActionControl.perform(
                  module,
                  new ObjectActionRequest(RUN, id, ObjectAction.CANCEL, null, ObjectOrigin.UI)))
          .isEqualTo(new ObjectActionOutcome.NoSuchObject());
    }
    assertThat(module.theActionsAskedOfIt()).isEmpty();
    ObjectActionControl.perform(
        module, new ObjectActionRequest(RUN, "pay_1", ObjectAction.CANCEL, null, ObjectOrigin.UI));
    assertThat(module.theActionsAskedOfIt()).hasSize(1);
  }

  @Test
  void a_follow_up_on_an_object_id_holding_a_nul_is_answered_as_one_on_an_unknown_object() {
    ProviderDouble module = new ProviderDouble().holding("pay_1");
    FollowUpOutcome unknown =
        FollowUpControl.perform(
            module, new FollowUpRequest(RUN, "pay_9", "settle", ObjectOrigin.UI), Instant.EPOCH);

    for (String id : HOLDING_A_NUL) {
      assertThat(
              FollowUpControl.perform(
                  module, new FollowUpRequest(RUN, id, "settle", ObjectOrigin.UI), Instant.EPOCH))
          .isEqualTo(unknown);
    }
    assertThat(module.theIdentifiersItWasReadFor()).containsExactly("pay_9");
  }

  @Test
  void
      a_page_after_a_cursor_holding_a_nul_is_answered_as_one_after_a_cursor_the_run_does_not_hold() {
    ProviderDouble module = new ProviderDouble().holding("pay_1");

    for (String after : HOLDING_A_NUL) {
      assertThat(ProviderObjectPage.of(module, new ProviderObjectQuery(RUN, after, 1)))
          .isEqualTo(new ProviderObjectPage.NoSuchCursor());
    }
    assertThat(ProviderObjectPage.of(module, new ProviderObjectQuery(RUN, "pay_1", 1)))
        .isInstanceOf(ProviderObjectPage.Listed.class);
  }
}
