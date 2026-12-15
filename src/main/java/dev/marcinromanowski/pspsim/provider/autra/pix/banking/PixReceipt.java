package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

record PixReceipt(
    String endToEnd,
    Instant paidAt,
    String eventId,
    String tenantId,
    AutraJson.JsonObject payer,
    ObjectOrigin origin) {
  static PixReceipt received(String tenantId, Instant now, IdGenerator ids, ObjectOrigin origin) {
    Instant paid = now.truncatedTo(ChronoUnit.MICROS);
    if (!PixEndToEnd.fits(paid)) {
      throw new IllegalArgumentException(
          "The payment time must fit a UUID v7 timestamp and a four-digit Pix year, from 1970 through 9999.");
    }
    String event = AutraIdentifiers.timeOrderedUuidAt(paid, ids);
    Map<String, AutraJson> payer = new LinkedHashMap<>();
    payer.put("name", AutraJson.text("Simulator Payer"));
    payer.put("document", AutraJson.text("00000000000"));
    payer.put("bank", AutraJson.text("00000000"));
    payer.put("branch", AutraJson.text("0001"));
    payer.put("account", AutraJson.text("00000001"));
    return new PixReceipt(
        PixEndToEnd.at(paid, ids), paid, event, tenantId, AutraJson.object(payer), origin);
  }
}
