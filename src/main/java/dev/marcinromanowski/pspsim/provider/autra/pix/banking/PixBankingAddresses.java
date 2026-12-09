package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.audit.TheAccountARowNames;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

final class PixBankingAddresses {
  static final String SPACE = "pix-banking:";

  private PixBankingAddresses() {}

  static String encoded(String kind, String owner, String account, String id) {
    return SPACE + kind + ":" + encode(owner) + ":" + encode(account) + ":" + encode(id);
  }

  static Optional<List<String>> decoded(String kind, String value) {
    String prefix = SPACE + kind + ":";
    if (!value.startsWith(prefix)) {
      return Optional.empty();
    }
    String[] parts = value.substring(prefix.length()).split(":", -1);
    if (parts.length != 3) {
      return Optional.empty();
    }
    try {
      List<String> segments = List.of(decode(parts[0]), decode(parts[1]), decode(parts[2]));
      return encoded(kind, segments.get(0), segments.get(1), segments.get(2)).equals(value)
              && segments.getFirst().codePointCount(0, segments.getFirst().length())
                  <= TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS
          ? Optional.of(segments)
          : Optional.empty();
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
    if (value.isEmpty() || !ANulCharacter.isAbsentFrom(value)) {
      throw new IllegalArgumentException("An address segment must be non-empty and free of NUL.");
    }
    return value;
  }
}
