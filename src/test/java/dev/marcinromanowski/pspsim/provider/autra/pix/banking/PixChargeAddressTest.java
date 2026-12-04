package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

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
}
