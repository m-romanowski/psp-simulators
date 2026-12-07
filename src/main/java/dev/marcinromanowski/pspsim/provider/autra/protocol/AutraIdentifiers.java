package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import java.util.Locale;
import java.util.regex.Pattern;

public final class AutraIdentifiers {

  public static final int UUID_HEX_DIGITS = 32;

  private static final Pattern A_UUID =
      Pattern.compile(
          "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

  private AutraIdentifiers() {}

  public static boolean isAUuid(String value) {
    return A_UUID.matcher(value).matches();
  }

  public static String randomUuidOf(IdGenerator ids) {
    String hex = uuidOf(ids);
    char variant = "89ab".charAt(Character.digit(hex.charAt(19), 16) & 3);
    return hex.substring(0, 14) + "4" + hex.substring(15, 19) + variant + hex.substring(20);
  }

  public static String uuidOf(IdGenerator ids) {
    String hex = ids.hex(UUID_HEX_DIGITS).toLowerCase(Locale.ROOT);
    return hex.substring(0, 8)
        + "-"
        + hex.substring(8, 12)
        + "-"
        + hex.substring(12, 16)
        + "-"
        + hex.substring(16, 20)
        + "-"
        + hex.substring(20, 32);
  }
}
