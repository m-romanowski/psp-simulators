package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.util.Optional;

record PixChargeAddress(String owner, String account, String id) {
  private static final String KIND = "charge";

  String encoded() {
    return PixBankingAddresses.encoded(KIND, owner, account, id);
  }

  static Optional<PixChargeAddress> decoded(String value) {
    return PixBankingAddresses.decoded(KIND, value)
        .map(segments -> new PixChargeAddress(segments.get(0), segments.get(1), segments.get(2)));
  }
}
