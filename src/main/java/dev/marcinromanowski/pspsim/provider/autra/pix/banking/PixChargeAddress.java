package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

record PixChargeAddress(String owner, String account, String id) {
  private static final String KIND = "charge";

  String encoded() {
    return PixBankingAddresses.encoded(KIND, owner, account, id);
  }

  String payerPathUnder(TestRunId run) {
    return AutraPixBanking.PAYER_PATH
        + "?"
        + TestRunId.THE_PARAMETER_A_REQUEST_NAMES_IT_IN
        + "="
        + URLEncoder.encode(run.value(), StandardCharsets.UTF_8)
        + "&charge="
        + URLEncoder.encode(encoded(), StandardCharsets.UTF_8);
  }

  static Optional<PixChargeAddress> decoded(String value) {
    return PixBankingAddresses.decoded(KIND, value)
        .map(segments -> new PixChargeAddress(segments.get(0), segments.get(1), segments.get(2)));
  }
}
