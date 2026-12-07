package dev.marcinromanowski.pspsim.provider.autra.protocol;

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

class AutraIdentifiersTest {
  @ParameterizedTest
  @CsvSource({
    "0123456789abcdef0123456789abcdef,01234567-89ab-4def-8123-456789abcdef",
    "0123456789ABCDEF0123456789ABCDEF,01234567-89ab-4def-8123-456789abcdef",
    "ffffffffffffffffffffffffffffffff,ffffffff-ffff-4fff-bfff-ffffffffffff",
    "00000000000000000000000000000000,00000000-0000-4000-8000-000000000000",
    "00000000000000005000000000000000,00000000-0000-4000-9000-000000000000",
    "00000000000000006000000000000000,00000000-0000-4000-a000-000000000000"
  })
  void a_random_uuid_carries_version_four_and_the_rfc_variant(String hex, String expected) {
    IdGenerator ids = mock(IdGenerator.class);
    when(ids.hex(32)).thenReturn(hex);
    assertThat(AutraIdentifiers.randomUuidOf(ids))
        .isEqualTo(expected)
        .matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
  }

  @ParameterizedTest
  @CsvSource({
    "2026-12-04T10:00:00.123456Z,ABCDEF1234567890ABCD,01a2407f-157b-7abc-8def-1234567890ab",
    "1970-01-01T00:00:00Z,00000000000000000000,00000000-0000-7000-8000-000000000000",
    "+10889-08-02T05:31:50.655999999Z,ffffffffffffffffffff,ffffffff-ffff-7fff-8fff-ffffffffffff"
  })
  void a_time_ordered_uuid_carries_the_milliseconds_version_seven_and_the_rfc_variant(
      String at, String hex, String expected) {
    IdGenerator ids = mock(IdGenerator.class);
    when(ids.hex(20)).thenReturn(hex);
    assertThat(AutraIdentifiers.timeOrderedUuidAt(Instant.parse(at), ids))
        .isEqualTo(expected)
        .matches("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-8[0-9a-f]{3}-[0-9a-f]{12}");
  }

  @ParameterizedTest
  @ValueSource(strings = {"1969-12-31T23:59:59.999999999Z", "+10889-08-02T05:31:50.656Z"})
  void a_time_ordered_uuid_refuses_a_moment_its_48_bit_timestamp_cannot_hold(String at) {
    IdGenerator ids = mock(IdGenerator.class);
    assertThatThrownBy(() -> AutraIdentifiers.timeOrderedUuidAt(Instant.parse(at), ids))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("A UUID v7 timestamp holds milliseconds from 1970 up to, not including, 2^48.");
    verifyNoInteractions(ids);
  }
}
