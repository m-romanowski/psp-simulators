package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.audit.TheAccountARowNames;
import java.util.List;
import org.junit.jupiter.api.Test;

class PixChargeAddressTest {
  @Test
  void addresses_preserve_every_utf8_segment_and_require_canonical_encoding() {
    PixChargeAddress address = new PixChargeAddress("a", "b", "abc");
    assertThat(address.encoded()).isEqualTo("pix-banking:charge:YQ:Yg:YWJj");
    assertThat(PixChargeAddress.decoded(address.encoded())).contains(address);
    PixChargeAddress unicode = new PixChargeAddress("żółć:owner", "account/one", "native-id");
    assertThat(PixChargeAddress.decoded(unicode.encoded())).contains(unicode);
    for (String invalid :
        List.of(
            "abc",
            "pix-banking:reversal:YQ:Yg:YWJj",
            "pix-banking:charge:YQ:Yg",
            "pix-banking:charge:YQ:Yg:YWJj:extra",
            "pix-banking:charge::Yg:YWJj",
            "pix-banking:charge:YQ==:Yg:YWJj",
            "pix-banking:charge:YR:Yg:YWJj",
            "pix-banking:charge:_w:Yg:YWJj",
            "pix-banking:charge:!:Yg:YWJj")) {
      assertThat(PixChargeAddress.decoded(invalid)).as(invalid).isEmpty();
    }
  }

  @Test
  void an_address_with_a_nul_in_any_segment_is_no_address() {
    String nul = "a" + (char) 0 + "b";
    for (PixChargeAddress unstorable :
        List.of(
            new PixChargeAddress(nul, "b", "abc"),
            new PixChargeAddress("a", nul, "abc"),
            new PixChargeAddress("a", "b", nul))) {
      assertThat(PixChargeAddress.decoded(unstorable.encoded())).as(unstorable.encoded()).isEmpty();
    }
  }

  @Test
  void an_address_whose_owner_is_longer_than_any_configured_account_is_no_address() {
    String emoji = new String(Character.toChars(0x1F600));
    for (String character : List.of("a", emoji)) {
      String widest = character.repeat(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS);
      PixChargeAddress held = new PixChargeAddress(widest, "b", "abc");
      assertThat(PixChargeAddress.decoded(held.encoded())).as(character).contains(held);
      PixChargeAddress wider = new PixChargeAddress(widest + character, "b", "abc");
      assertThat(PixChargeAddress.decoded(wider.encoded())).as(character).isEmpty();
    }
  }
}
