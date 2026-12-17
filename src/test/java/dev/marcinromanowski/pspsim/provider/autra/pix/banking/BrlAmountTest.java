package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BrlAmountTest {
  @ParameterizedTest
  @CsvSource({
    "20.00,20.00,20",
    "100,100,100",
    "20.5,20.5,20.5",
    "0.01,0.01,0.01",
    "9999999999.99,9999999999.99,9999999999.99",
    "1e2,100,100",
    "1e9,1000000000,1000000000",
    "2000e-2,20.00,20",
    "2.0E1,20,20",
    "50.000,50,50",
    "20.000,20,20",
    "0.0100,0.01,0.01",
    "20.5000,20.5,20.5",
    "9999999999.9900,9999999999.99,9999999999.99"
  })
  void exact_cents_keep_supported_places_and_compare_without_trailing_zeros(
      String sent, String kept, String compared) {
    BrlAmount amount = BrlAmount.of(sent).orElseThrow();
    assertThat(amount.value().toString()).isEqualTo(kept);
    assertThat(amount.compared()).isEqualTo(compared);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "twenty",
        "0",
        "0.00",
        "-1",
        "0.001",
        "1.001",
        "0.00100",
        "10000000000",
        "1e10",
        "1e2147483649",
        "100e2147483647",
        "1e-2147483647",
        "1e-20000"
      })
  void an_amount_outside_the_brl_shape_is_refused(String sent) {
    assertThat(BrlAmount.of(sent)).isEmpty();
  }
}
