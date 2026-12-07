package dev.marcinromanowski.pspsim.provider.autra.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
}
