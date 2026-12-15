package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PixEndToEndTest {
  private final IdGenerator ids = mock(IdGenerator.class);

  @ParameterizedTest
  @CsvSource({
    "1970-01-01T00:00:00Z, E00000000197001010000ABCDEF12345",
    "2026-12-04T10:00:59.999999Z, E00000000202612041000ABCDEF12345",
    "9999-12-31T23:59:59.999999Z, E00000000999912312359ABCDEF12345"
  })
  void an_end_to_end_is_the_simulator_ispb_the_utc_minute_and_eleven_drawn_digits(
      String moment, String expected) {
    when(ids.hex(11)).thenReturn("abcdef12345");

    assertThat(PixEndToEnd.at(Instant.parse(moment), ids)).isEqualTo(expected);
  }

  @ParameterizedTest
  @ValueSource(strings = {"1969-12-31T23:59:59.999999Z", "+10000-01-01T00:00:00Z"})
  void a_moment_without_a_four_digit_year_after_1969_is_refused_before_anything_is_drawn(
      String moment) {
    assertThat(PixEndToEnd.fits(Instant.parse(moment))).isFalse();
    assertThatThrownBy(() -> PixEndToEnd.at(Instant.parse(moment), ids))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "A Pix endToEnd carries a four-digit year, so the moment it names must fall from 1970"
                + " through 9999.");
    verifyNoInteractions(ids);
  }
}
