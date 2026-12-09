package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.util.Optional;

record PixReversalAddress(String owner, String account, String id) {
  private static final String KIND = "reversal";

  String encoded() {
    return PixBankingAddresses.encoded(KIND, owner, account, id);
  }

  static Optional<PixReversalAddress> decoded(String value) {
    return PixBankingAddresses.decoded(KIND, value)
        .map(segments -> new PixReversalAddress(segments.get(0), segments.get(1), segments.get(2)));
  }
}
