package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;

record PixReceipt(
    String endToEnd,
    Instant paidAt,
    String eventId,
    String tenantId,
    AutraJson.JsonObject payer,
    ObjectOrigin origin) {
  private static final Instant LAST_PAYMENT = Instant.parse("9999-12-31T23:59:59.999999Z");
  private static final DateTimeFormatter END_TIME =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm", Locale.ROOT).withZone(ZoneOffset.UTC);

  static PixReceipt received(String tenantId, Instant now, IdGenerator ids, ObjectOrigin origin) {
    Instant paid = now.truncatedTo(ChronoUnit.MICROS);
    if (paid.isBefore(Instant.EPOCH) || paid.isAfter(LAST_PAYMENT)) {
      throw new IllegalArgumentException(
          "The payment time must fit a UUID v7 timestamp and a four-digit Pix year, from 1970 through 9999.");
    }
    String random = ids.hex(20).toLowerCase(Locale.ROOT);
    long millis = paid.toEpochMilli();
    String timestamp = String.format(Locale.ROOT, "%012x", millis);
    String event =
        timestamp.substring(0, 8)
            + "-"
            + timestamp.substring(8)
            + "-7"
            + random.substring(0, 3)
            + "-8"
            + random.substring(3, 6)
            + "-"
            + random.substring(6, 18);
    return new PixReceipt(
        "E00000000" + END_TIME.format(paid) + ids.hex(11).toUpperCase(Locale.ROOT),
        paid,
        event,
        tenantId,
        AutraJson.object(
            Map.of(
                "name",
                AutraJson.text("Simulator Payer"),
                "document",
                AutraJson.text("00000000000"),
                "bank",
                AutraJson.text("00000000"),
                "branch",
                AutraJson.text("0001"),
                "account",
                AutraJson.text("00000001"))),
        origin);
  }
}
