package dev.marcinromanowski.pspsim.provider.autra;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class AutraMoments {

  private static final DateTimeFormatter AS_AUTRA_WRITES_A_MOMENT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
          .withZone(ZoneOffset.UTC);

  private AutraMoments() {}

  static String asAutraWritesIt(Instant at) {
    return AS_AUTRA_WRITES_A_MOMENT.format(at);
  }
}
