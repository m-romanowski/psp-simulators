package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class AutraAuthorizerMessage {

  public static final String SETTING = "autra.authorizer-rejected-message";

  public static final String DEFAULT = "05 - Do not honor";

  public static final String SHAPE = "[0-9]{2} - .+";

  private static final Pattern ADMITTED = Pattern.compile(SHAPE);

  private AutraAuthorizerMessage() {}

  public static String of(String property, @Nullable String declared) {
    if (declared == null || declared.isBlank()) {
      return DEFAULT;
    }
    if (!ADMITTED.matcher(declared).matches()) {
      throw new IllegalArgumentException(
          property
              + " must match "
              + SHAPE
              + ", the grammar every msg provider autra publishes beside AUTHORIZER_REJECTED is"
              + " written in: a two-digit issuer code, a space, a hyphen, a space and the text");
    }
    return declared;
  }
}
