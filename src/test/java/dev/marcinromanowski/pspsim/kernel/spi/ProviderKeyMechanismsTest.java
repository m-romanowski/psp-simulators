package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProviderKeyMechanismsTest {

  private static final ProviderId GROW = ProviderId.of("grow");

  private static final String UNIQUE = "transactionUniqueIdentifier";

  private static final String GROUP = "transactionGroupIdentifier";

  private static final String NO_REPLAY = "provider grow replays nothing anywhere";

  private static final String NO_CURRENT_STATE = "provider grow answers no repeat as it stands";

  private static final String CHARGE = "POST /charges";

  private static final String REVERSAL = "POST /reversals";

  @Test
  void a_provider_with_no_idempotency_key_says_what_it_has_instead_rather_than_leaving_it_blank() {
    ProviderKeyMechanisms mechanisms =
        new ProviderKeyMechanisms(
            GROW,
            List.of(
                new DeclaredKey(
                    UNIQUE,
                    KeyRole.DUPLICATE_DETECTION_KEY,
                    KeyCarriage.REQUEST_FIELD,
                    "every submission of this business",
                    TestKeyClaims.NEVER_HELD,
                    List.of())),
            Map.of(
                KeyRole.TRUE_IDEMPOTENCY_KEY,
                NO_REPLAY,
                KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
                NO_CURRENT_STATE,
                KeyRole.CORRELATION_KEY,
                "provider grow correlates nothing on this contract"),
            answered -> answered);

    assertThat(mechanisms.has(KeyRole.TRUE_IDEMPOTENCY_KEY)).isFalse();
    assertThat(mechanisms.theAbsenceOf(KeyRole.TRUE_IDEMPOTENCY_KEY)).isEqualTo(NO_REPLAY);
    assertThat(mechanisms.has(KeyRole.DUPLICATE_DETECTION_KEY)).isTrue();
    assertThat(mechanisms.inTheRoleOf(KeyRole.DUPLICATE_DETECTION_KEY))
        .singleElement()
        .extracting(DeclaredKey::name)
        .isEqualTo(UNIQUE);
    assertThat(mechanisms.inTheRoleOf(KeyRole.TRUE_IDEMPOTENCY_KEY)).isEmpty();
  }

  @Test
  void a_provider_that_accounts_for_neither_having_nor_lacking_a_role_is_refused() {
    List<DeclaredKey> oneDuplicateDetectionKey =
        List.of(
            new DeclaredKey(
                UNIQUE,
                KeyRole.DUPLICATE_DETECTION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "every submission of this business",
                TestKeyClaims.NEVER_HELD,
                List.of()));
    Map<KeyRole, String> sayingNothingOfCorrelation =
        Map.of(
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            NO_REPLAY,
            KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
            NO_CURRENT_STATE);

    assertThatThrownBy(
            () ->
                new ProviderKeyMechanisms(
                    GROW,
                    oneDuplicateDetectionKey,
                    sayingNothingOfCorrelation,
                    answered -> answered))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("correlation key")
        .hasMessageContaining("neither having nor lacking");
  }

  @Test
  void a_provider_that_both_declares_a_role_and_disclaims_it_is_refused() {
    List<DeclaredKey> oneDuplicateDetectionKey =
        List.of(
            new DeclaredKey(
                UNIQUE,
                KeyRole.DUPLICATE_DETECTION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "every submission of this business",
                TestKeyClaims.NEVER_HELD,
                List.of()));
    Map<KeyRole, String> denyingTheRoleItDeclared =
        Map.of(
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            NO_REPLAY,
            KeyRole.DUPLICATE_DETECTION_KEY,
            "provider grow refuses no repeat",
            KeyRole.CORRELATION_KEY,
            "provider grow correlates nothing",
            KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
            NO_CURRENT_STATE);

    assertThatThrownBy(
            () ->
                new ProviderKeyMechanisms(
                    GROW, oneDuplicateDetectionKey, denyingTheRoleItDeclared, answered -> answered))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at the same time declares that it has none");
  }

  @Test
  void a_provider_that_declares_one_key_twice_is_refused() {
    List<DeclaredKey> oneNameTwice =
        List.of(
            new DeclaredKey(
                UNIQUE,
                KeyRole.DUPLICATE_DETECTION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "every submission of this business",
                TestKeyClaims.NEVER_HELD,
                List.of()),
            new DeclaredKey(
                UNIQUE,
                KeyRole.CORRELATION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "the transaction it names",
                TestKeyClaims.NEVER_HELD,
                List.of()));
    Map<KeyRole, String> withoutATrueIdempotencyKey =
        Map.of(
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            NO_REPLAY,
            KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
            NO_CURRENT_STATE);

    assertThatThrownBy(
            () ->
                new ProviderKeyMechanisms(
                    GROW, oneNameTwice, withoutATrueIdempotencyKey, answered -> answered))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("declared twice");
  }

  @Test
  void a_provider_that_leaves_the_absence_of_a_role_blank_is_refused() {
    List<DeclaredKey> twoNamedKeys =
        List.of(
            new DeclaredKey(
                UNIQUE,
                KeyRole.DUPLICATE_DETECTION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "every submission of this business",
                TestKeyClaims.NEVER_HELD,
                List.of()),
            new DeclaredKey(
                GROUP,
                KeyRole.CORRELATION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "the group it names",
                TestKeyClaims.NEVER_HELD,
                List.of()));
    Map<KeyRole, String> sayingNothingInItsOwnWords =
        Map.of(
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            "  ",
            KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
            NO_CURRENT_STATE);

    assertThatThrownBy(
            () ->
                new ProviderKeyMechanisms(
                    GROW, twoNamedKeys, sayingNothingInItsOwnWords, answered -> answered))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("must say, in its own words");
  }

  @Test
  void a_key_with_no_scope_of_its_own_is_refused_because_the_core_owns_only_the_role() {
    assertThatThrownBy(
            () ->
                new DeclaredKey(
                    UNIQUE,
                    KeyRole.DUPLICATE_DETECTION_KEY,
                    KeyCarriage.REQUEST_FIELD,
                    "",
                    TestKeyClaims.NEVER_HELD,
                    List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("what its repeat is compared against");
  }

  @Test
  void a_key_with_no_name_is_refused_because_no_request_could_be_matched_to_it() {
    assertThatThrownBy(
            () ->
                new DeclaredKey(
                    "",
                    KeyRole.CORRELATION_KEY,
                    KeyCarriage.HEADER,
                    "the object",
                    TestKeyClaims.NEVER_HELD,
                    List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("names nothing a client sends");
  }

  @Test
  void a_request_recorded_under_a_key_the_provider_declares_nowhere_is_reported_and_not_guessed() {
    ProviderKeyMechanisms mechanisms = aGrowLikeProvider();

    assertThatThrownBy(() -> mechanisms.declarationOf("somethingElse", CHARGE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("recorded a request under key somethingElse for POST /charges")
        .hasMessageContaining("which it declares nowhere for that operation");
    assertThat(mechanisms.declarationOf(UNIQUE, CHARGE).role())
        .isEqualTo(KeyRole.DUPLICATE_DETECTION_KEY);
    assertThat(mechanisms.declarationOf(UNIQUE, REVERSAL).role())
        .isEqualTo(KeyRole.DUPLICATE_DETECTION_KEY);
    assertThat(mechanisms.key("somethingElse", CHARGE)).isEmpty();
  }

  @Test
  void one_key_name_declared_for_two_disjoint_operations_is_read_by_the_operation_recorded() {
    ProviderKeyMechanisms mechanisms =
        aProviderWith(
            List.of(
                idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of(CHARGE)),
                idempotencyKey(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY, List.of(REVERSAL))));

    assertThat(mechanisms.declarationOf("idempotencyKey", CHARGE).role())
        .isEqualTo(KeyRole.TRUE_IDEMPOTENCY_KEY);
    assertThat(mechanisms.declarationOf("idempotencyKey", REVERSAL).role())
        .isEqualTo(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY);
    assertThat(mechanisms.key("idempotencyKey", "POST /refunds")).isEmpty();
    assertThatThrownBy(() -> mechanisms.declarationOf("idempotencyKey", "POST /refunds"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("for POST /refunds");
  }

  @Test
  void one_key_name_declared_twice_for_an_operation_both_cover_is_refused() {
    assertThatThrownBy(
            () ->
                aProviderWith(
                    List.of(
                        idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of(CHARGE, REVERSAL)),
                        idempotencyKey(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY, List.of(REVERSAL)))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("key idempotencyKey is declared twice by provider grow")
        .hasMessageContaining("for an operation both declarations cover");
  }

  @Test
  void one_key_name_declared_for_every_operation_and_again_for_one_is_refused() {
    assertThatThrownBy(
            () ->
                aProviderWith(
                    List.of(
                        idempotencyKey(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY, List.of(REVERSAL)),
                        idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of()))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("declared twice");
  }

  @Test
  void a_declaration_with_no_operations_covers_every_operation_and_one_with_some_covers_those() {
    DeclaredKey everywhere = idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of());
    DeclaredKey charges = idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of(CHARGE));

    assertThat(everywhere.covers(CHARGE)).isTrue();
    assertThat(everywhere.covers(REVERSAL)).isTrue();
    assertThat(charges.covers(CHARGE)).isTrue();
    assertThat(charges.covers(REVERSAL)).isFalse();
  }

  @Test
  void declarations_overlap_only_under_one_name_and_a_shared_operation() {
    DeclaredKey everywhere = idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of());
    DeclaredKey charges = idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of(CHARGE));
    DeclaredKey reversals =
        idempotencyKey(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY, List.of(REVERSAL, CHARGE));
    DeclaredKey onlyReversals =
        idempotencyKey(KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY, List.of(REVERSAL));
    DeclaredKey anotherName =
        new DeclaredKey(
            "Idempotency-Key",
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            KeyCarriage.HEADER,
            "the account",
            TestKeyClaims.CLAIMED,
            List.of());

    assertThat(everywhere.overlaps(charges)).isTrue();
    assertThat(charges.overlaps(everywhere)).isTrue();
    assertThat(charges.overlaps(reversals)).isTrue();
    assertThat(charges.overlaps(onlyReversals)).isFalse();
    assertThat(everywhere.overlaps(anotherName)).isFalse();
  }

  @Test
  void a_declaration_naming_a_blank_operation_is_refused() {
    assertThatThrownBy(() -> idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, List.of(CHARGE, " ")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("key idempotencyKey names a blank operation");
  }

  @Test
  void the_operations_a_declaration_covers_cannot_be_changed_through_the_list_it_was_given() {
    List<String> given = new java.util.ArrayList<>(List.of(CHARGE));
    DeclaredKey charges = idempotencyKey(KeyRole.TRUE_IDEMPOTENCY_KEY, given);

    given.add(REVERSAL);

    assertThat(charges.operations()).containsExactly(CHARGE);
  }

  @Test
  void asking_what_a_provider_has_instead_of_a_role_it_does_declare_is_a_programming_error() {
    ProviderKeyMechanisms mechanisms = aGrowLikeProvider();

    assertThatThrownBy(() -> mechanisms.theAbsenceOf(KeyRole.DUPLICATE_DETECTION_KEY))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("declares a duplicate-detection key of its own");
  }

  private static ProviderKeyMechanisms aGrowLikeProvider() {
    return new ProviderKeyMechanisms(
        GROW,
        List.of(
            new DeclaredKey(
                UNIQUE,
                KeyRole.DUPLICATE_DETECTION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "every submission of this business",
                TestKeyClaims.NEVER_HELD,
                List.of()),
            new DeclaredKey(
                GROUP,
                KeyRole.CORRELATION_KEY,
                KeyCarriage.REQUEST_FIELD,
                "the group it names",
                TestKeyClaims.NEVER_HELD,
                List.of())),
        Map.of(
            KeyRole.TRUE_IDEMPOTENCY_KEY,
            NO_REPLAY,
            KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
            NO_CURRENT_STATE),
        answered -> answered);
  }

  private static DeclaredKey idempotencyKey(KeyRole role, List<String> operations) {
    return new DeclaredKey(
        "idempotencyKey",
        role,
        KeyCarriage.REQUEST_FIELD,
        "the account",
        TestKeyClaims.CLAIMED,
        operations);
  }

  private static ProviderKeyMechanisms aProviderWith(List<DeclaredKey> keys) {
    return new ProviderKeyMechanisms(
        GROW,
        keys,
        Map.of(
            KeyRole.DUPLICATE_DETECTION_KEY,
            "no duplicate check",
            KeyRole.CORRELATION_KEY,
            "no correlation key"),
        answered -> answered);
  }
}
