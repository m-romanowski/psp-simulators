package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class PixEndToEnd {
  static final Instant LAST_MOMENT = Instant.parse("9999-12-31T23:59:59.999999Z");
  static final String OUT_OF_RANGE =
      "A Pix endToEnd carries a four-digit year, so the moment it names must fall from 1970 through 9999.";
  private static final DateTimeFormatter END_TIME =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm", Locale.ROOT).withZone(ZoneOffset.UTC);

  private PixEndToEnd() {}

  static boolean fits(Instant moment) {
    return !moment.isBefore(Instant.EPOCH) && !moment.isAfter(LAST_MOMENT);
  }

  static String at(Instant moment, IdGenerator ids) {
    if (!fits(moment)) {
      throw new IllegalArgumentException(OUT_OF_RANGE);
    }
    return "E00000000" + END_TIME.format(moment) + ids.hex(11).toUpperCase(Locale.ROOT);
  }
}
