package dev.marcinromanowski.pspsim.kernel.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class TheAccountARowNamesTest {

  private static final String MERCHANT = "merchant-1";

  private static final String EMOJI = Character.toString(0x1F600);

  @Test
  void an_exchange_whose_credentials_reached_one_account_names_that_account() {
    assertThat(TheAccountARowNames.amongTheAccountsTheCredentialsMatched(List.of(MERCHANT)))
        .isEqualTo(MERCHANT);
  }

  @Test
  void an_exchange_whose_credentials_reached_no_account_names_none_rather_than_a_placeholder() {
    assertThat(TheAccountARowNames.amongTheAccountsTheCredentialsMatched(List.of())).isNull();
  }

  @Test
  void an_exchange_whose_credentials_reached_several_accounts_names_none_rather_than_the_first() {
    assertThat(TheAccountARowNames.amongTheAccountsTheCredentialsMatched(List.of(MERCHANT, "b")))
        .isNull();
  }

  @Test
  void a_blank_identity_names_no_account_so_no_row_can_carry_one_a_filter_could_never_match() {
    assertThat(TheAccountARowNames.theIdentityOrNone(null)).isNull();
    assertThat(TheAccountARowNames.theIdentityOrNone("")).isNull();
    assertThat(TheAccountARowNames.theIdentityOrNone("   ")).isNull();
  }

  @Test
  void an_identity_a_tester_typed_is_stored_without_the_spaces_around_it() {
    assertThat(TheAccountARowNames.theIdentityOrNone("  " + MERCHANT + " ")).isEqualTo(MERCHANT);
  }

  @Test
  void a_blank_narrowing_is_refused_because_it_would_keep_the_rows_naming_no_account_at_all() {
    assertThatThrownBy(() -> TheAccountARowNames.refuseAnIdentityNoRowCouldCarry("accountId", " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "accountId is blank, and a trail narrowed to a blank account would keep the rows that"
                + " name no account at all rather than the rows of one account");
  }

  @Test
  void an_identity_wider_than_a_row_holds_names_an_account_no_row_could_carry() {
    assertThatThrownBy(
            () -> TheAccountARowNames.refuseAnIdentityNoRowCouldCarry("accountId", "a".repeat(129)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "accountId must be at most 128 characters, which is the widest identity a row holds,"
                + " so a longer one names an account no row could carry");
  }

  @Test
  void the_widest_identity_a_row_holds_is_itself_a_narrowing_the_trail_accepts() {
    assertThatCode(
            () -> TheAccountARowNames.refuseAnIdentityNoRowCouldCarry("accountId", "a".repeat(128)))
        .doesNotThrowAnyException();
    assertThat(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS).isEqualTo(128);
  }

  @Test
  void an_identity_is_as_wide_as_its_code_points_however_many_utf16_units_they_span() {
    String widest = EMOJI.repeat(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS);
    assertThat(widest.length()).isGreaterThan(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS);

    assertThatCode(() -> TheAccountARowNames.refuseAnIdentityNoRowCouldCarry("accountId", widest))
        .doesNotThrowAnyException();
    assertThatThrownBy(
            () -> TheAccountARowNames.refuseAnIdentityNoRowCouldCarry("accountId", widest + EMOJI))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "accountId must be at most 128 characters, which is the widest identity a row holds,"
                + " so a longer one names an account no row could carry");
  }

  @Test
  void an_identity_holding_a_nul_names_an_account_no_row_could_carry() {
    String nul = String.valueOf((char) 0);
    for (String identity : List.of(nul + MERCHANT, MERCHANT + nul)) {
      assertThatThrownBy(
              () -> TheAccountARowNames.refuseAnIdentityNoRowCouldCarry("accountId", identity))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage(
              "accountId"
                  + " contains a NUL character (U+0000), and no PostgreSQL text column this simulator keeps a value in can hold one");
    }
  }

  @Test
  void a_row_names_no_account_where_the_identity_it_was_handed_is_one_no_row_could_carry() {
    String nul = String.valueOf((char) 0);
    String widest = EMOJI.repeat(128);

    assertThat(TheAccountARowNames.theIdentityARowCanCarryOrNone(MERCHANT + nul)).isNull();
    assertThat(TheAccountARowNames.theIdentityARowCanCarryOrNone(nul)).isNull();
    assertThat(TheAccountARowNames.theIdentityARowCanCarryOrNone(widest + EMOJI)).isNull();
    assertThat(TheAccountARowNames.theIdentityARowCanCarryOrNone(" " + widest + " "))
        .isEqualTo(widest);
    assertThat(TheAccountARowNames.theIdentityARowCanCarryOrNone(" ")).isNull();
    assertThat(TheAccountARowNames.theIdentityOrNone(widest + EMOJI)).isEqualTo(widest + EMOJI);
  }
}
