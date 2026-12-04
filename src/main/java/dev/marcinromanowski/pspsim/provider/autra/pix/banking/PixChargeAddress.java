package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

record PixChargeAddress(String owner, String account, String id) {
  static final String SPACE = "pix-banking:";
  private static final String PREFIX = SPACE + "charge:";

  String encoded() {
    return PREFIX + encode(owner) + ":" + encode(account) + ":" + encode(id);
  }

  static Optional<PixChargeAddress> decoded(String value) {
    if (!value.startsWith(PREFIX)) {
      return Optional.empty();
    }
    String[] parts = value.substring(PREFIX.length()).split(":", -1);
    if (parts.length != 3) {
      return Optional.empty();
    }
    try {
      PixChargeAddress address =
          new PixChargeAddress(decode(parts[0]), decode(parts[1]), decode(parts[2]));
      return address.encoded().equals(value) ? Optional.of(address) : Optional.empty();
    } catch (IllegalArgumentException | CharacterCodingException invalidAddress) {
      return Optional.empty();
    }
  }

  private static String encode(String value) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(value.getBytes(StandardCharsets.UTF_8));
  }

  private static String decode(String part) throws CharacterCodingException {
    String value =
        StandardCharsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(Base64.getUrlDecoder().decode(part)))
            .toString();
    if (value.isEmpty()) {
      throw new IllegalArgumentException("An address segment cannot be empty.");
    }
    return value;
  }
}
