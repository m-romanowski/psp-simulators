package dev.marcinromanowski.pspsim.provider.autra.protocol;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class AutraMoments {

  private static final DateTimeFormatter AS_AUTRA_WRITES_A_MOMENT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC);

  private AutraMoments() {}

  public static String asAutraWritesIt(Instant at) {
    return AS_AUTRA_WRITES_A_MOMENT.format(at);
  }
}
