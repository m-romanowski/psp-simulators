package dev.marcinromanowski.pspsim.kernel.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TheVerdictAtItsSequenceTest {

  @Test
  void a_repeat_that_ran_the_operation_is_named_by_the_role_of_its_key() {
    assertThat(KeyRole.TRUE_IDEMPOTENCY_KEY.aRepeatThatRanTheOperation())
        .isEqualTo(ExchangeVerdict.FIRST_REQUEST);
    assertThat(KeyRole.DUPLICATE_DETECTION_KEY.aRepeatThatRanTheOperation())
        .isEqualTo(ExchangeVerdict.REPEAT_ADMITTED);
    assertThat(KeyRole.CORRELATION_KEY.aRepeatThatRanTheOperation())
        .isEqualTo(ExchangeVerdict.CORRELATED_RETRY);
    assertThat(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY.aRepeatThatRanTheOperation())
        .isEqualTo(ExchangeVerdict.FIRST_REQUEST);
  }

  @Test
  void a_current_state_key_is_published_beside_the_true_idempotency_key() {
    assertThat(KeyRole.values())
        .containsExactly(
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
            KeyRole.DUPLICATE_DETECTION_KEY,
            KeyRole.CORRELATION_KEY);
    assertThat(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY.publishedName())
        .isEqualTo("current-state idempotency key");
    assertThat(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY.whatARepeatDoes())
        .isEqualTo(
            "a repeat under this key runs nothing again and answers the object the first request"
                + " created, as it stands now: the provider keeps the object rather than the"
                + " answer, so a repeat reads whatever has happened to that object since");
  }

  @Test
  void each_role_admits_its_own_verdicts_and_a_refusal_while_the_key_was_held() {
    Map<KeyRole, Set<ExchangeVerdict>> admitted = new EnumMap<>(KeyRole.class);
    for (KeyRole role : KeyRole.values()) {
      Set<ExchangeVerdict> verdicts = EnumSet.noneOf(ExchangeVerdict.class);
      for (ExchangeVerdict verdict : ExchangeVerdict.values()) {
        if (verdict.isAdmittedUnder(role)) {
          verdicts.add(verdict);
        }
      }
      admitted.put(role, verdicts);
    }

    assertThat(admitted)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                KeyRole.TRUE_IDEMPOTENCY_KEY,
                EnumSet.of(
                    ExchangeVerdict.FIRST_REQUEST,
                    ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY,
                    ExchangeVerdict.CONFLICTING_PAYLOAD,
                    ExchangeVerdict.REFUSED_WHILE_THE_KEY_WAS_HELD),
                KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
                EnumSet.of(
                    ExchangeVerdict.FIRST_REQUEST,
                    ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS,
                    ExchangeVerdict.CONFLICTING_PAYLOAD,
                    ExchangeVerdict.REFUSED_WHILE_THE_KEY_WAS_HELD),
                KeyRole.DUPLICATE_DETECTION_KEY,
                EnumSet.of(
                    ExchangeVerdict.FIRST_REQUEST,
                    ExchangeVerdict.DUPLICATE_KEY_REFUSAL,
                    ExchangeVerdict.REPEAT_ADMITTED,
                    ExchangeVerdict.REFUSED_WHILE_THE_KEY_WAS_HELD),
                KeyRole.CORRELATION_KEY,
                EnumSet.of(
                    ExchangeVerdict.FIRST_REQUEST,
                    ExchangeVerdict.CORRELATED_RETRY,
                    ExchangeVerdict.REFUSED_WHILE_THE_KEY_WAS_HELD)));
  }

  @Test
  void a_repeat_answered_with_the_object_as_it_stands_ran_nothing_and_is_ordered_after_the_claim() {
    assertThat(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS.couldHaveChangedState()).isFalse();
    assertThat(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS.isAnsweredAfterTheRequestThatRan())
        .isTrue();
    assertThat(
            ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS
                .isOrderedAgainstTheRequestThatClaimedTheKey())
        .isTrue();
    assertThat(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS.describedAs())
        .isEqualTo(
            "the object the request that ran the operation created, answered as it stood when"
                + " this repeat arrived, without running the operation again");
  }

  @Test
  void a_request_that_ran_the_operation_is_a_first_request_where_no_request_ran_before_it() {
    assertThat(KeyedOutcome.RAN_THE_OPERATION.recordedWhereNoRequestRanTheOperation())
        .isEqualTo(ExchangeVerdict.FIRST_REQUEST);
  }

  @Test
  void a_request_that_ran_after_another_is_the_repeat_its_role_admits() {
    for (KeyRole role : KeyRole.values()) {
      assertThat(KeyedOutcome.RAN_THE_OPERATION.recordedAfterTheRequestThatRanTheOperation(role))
          .as(role.name())
          .isEqualTo(role.aRepeatThatRanTheOperation());
    }
  }

  @Test
  void a_refusal_or_a_replay_is_recorded_as_itself_wherever_it_lands() {
    for (KeyRole role : KeyRole.values()) {
      assertThat(bothPlacesOf(KeyedOutcome.REFUSED_AS_A_DUPLICATE, role))
          .containsOnly(ExchangeVerdict.DUPLICATE_KEY_REFUSAL);
      assertThat(bothPlacesOf(KeyedOutcome.REPLAYED, role))
          .containsOnly(ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY);
      assertThat(bothPlacesOf(KeyedOutcome.ANSWERED_THE_OBJECT_AS_IT_STANDS, role))
          .containsOnly(ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS);
      assertThat(bothPlacesOf(KeyedOutcome.REFUSED_AS_A_CONFLICT, role))
          .containsOnly(ExchangeVerdict.CONFLICTING_PAYLOAD);
      assertThat(bothPlacesOf(KeyedOutcome.REFUSED_WHILE_THE_KEY_WAS_HELD, role))
          .containsOnly(ExchangeVerdict.REFUSED_WHILE_THE_KEY_WAS_HELD);
    }
  }

  @Test
  void the_verdicts_that_ran_the_operation_are_the_three_that_could_have_changed_state() {
    assertThat(ExchangeVerdict.THAT_RAN_THE_OPERATION)
        .containsExactly(
            ExchangeVerdict.FIRST_REQUEST,
            ExchangeVerdict.REPEAT_ADMITTED,
            ExchangeVerdict.CORRELATED_RETRY);
    assertThat(ExchangeVerdict.DUPLICATE_KEY_REFUSAL.couldHaveChangedState()).isFalse();
    assertThat(ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY.couldHaveChangedState()).isFalse();
    assertThat(ExchangeVerdict.CONFLICTING_PAYLOAD.couldHaveChangedState()).isFalse();
    assertThat(ExchangeVerdict.REFUSED_WHILE_THE_KEY_WAS_HELD.couldHaveChangedState()).isFalse();
  }

  @Test
  void only_a_replay_a_conflict_and_an_answer_as_it_stands_presuppose_a_request_that_ran() {
    for (ExchangeVerdict verdict : ExchangeVerdict.values()) {
      assertThat(verdict.isAnsweredAfterTheRequestThatRan())
          .as(verdict.name())
          .isEqualTo(
              verdict == ExchangeVerdict.TRUE_IDEMPOTENT_REPLAY
                  || verdict == ExchangeVerdict.CONFLICTING_PAYLOAD
                  || verdict == ExchangeVerdict.OBJECT_ANSWERED_AS_IT_STANDS);
    }
  }

  private static List<ExchangeVerdict> bothPlacesOf(KeyedOutcome outcome, KeyRole role) {
    return List.of(
        outcome.recordedWhereNoRequestRanTheOperation(),
        outcome.recordedAfterTheRequestThatRanTheOperation(role));
  }
}
