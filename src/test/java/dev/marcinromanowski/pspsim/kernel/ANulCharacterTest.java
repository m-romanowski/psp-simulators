package dev.marcinromanowski.pspsim.kernel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ANulCharacterTest {

  private static final String NUL = String.valueOf((char) 0);

  @Test
  void text_with_no_nul_is_free_of_one_whatever_else_it_carries() {
    for (String text : List.of("", " ", "merchant-1", Character.toString(0x1F600), "\u0001")) {
      assertThat(ANulCharacter.isAbsentFrom(text)).as(text).isTrue();
      assertThatCode(() -> ANulCharacter.refuseIn("accountId", text)).doesNotThrowAnyException();
    }
  }

  @Test
  void text_holding_a_nul_anywhere_is_refused_naming_the_property() {
    for (String text : List.of(NUL, NUL + "a", "a" + NUL + "b", "ab" + NUL)) {
      assertThat(ANulCharacter.isAbsentFrom(text)).isFalse();
      assertThatThrownBy(() -> ANulCharacter.refuseIn("accountId", text))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage(
              "accountId contains a NUL character (U+0000), and no PostgreSQL text column this"
                  + " simulator keeps a value in can hold one");
    }
  }
}
