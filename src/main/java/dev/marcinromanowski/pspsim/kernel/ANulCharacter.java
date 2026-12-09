package dev.marcinromanowski.pspsim.kernel;

public final class ANulCharacter {

  public static final String HOLDS_A_NUL =
      " contains a NUL character (U+0000), and no PostgreSQL text column this simulator keeps a"
          + " value in can hold one";

  private static final char NUL = '\u0000';

  private ANulCharacter() {}

  public static boolean isAbsentFrom(String text) {
    return text.indexOf(NUL) < 0;
  }

  public static void refuseIn(String property, String text) {
    if (!isAbsentFrom(text)) {
      throw new IllegalArgumentException(property + HOLDS_A_NUL);
    }
  }
}
