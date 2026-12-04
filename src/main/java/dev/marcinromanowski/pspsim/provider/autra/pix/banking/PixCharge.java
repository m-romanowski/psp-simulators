package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.money.Amount;
import dev.marcinromanowski.pspsim.kernel.money.Ledger;
import dev.marcinromanowski.pspsim.kernel.spi.HostedSessionFacts;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectIdentity;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectKind;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

record PixCharge(
    TestRunId run,
    PixChargeAddress address,
    String txId,
    String pixKey,
    BigDecimal amount,
    long expirationSeconds,
    Instant createdAt,
    Instant expiresAt,
    String qrCode,
    String fingerprint,
    String originalResponse,
    ObjectOrigin origin) {
  private static final ProviderObjectKind KIND =
      new ProviderObjectKind(
          "a Pix Banking charge",
          "An immediate Pix charge received into an Autra digital account.");

  PixCharge withOriginalResponse(String response) {
    return new PixCharge(
        run,
        address,
        txId,
        pixKey,
        amount,
        expirationSeconds,
        createdAt,
        expiresAt,
        qrCode,
        fingerprint,
        response,
        origin);
  }

  String statusAt(Instant now) {
    return now.isBefore(expiresAt) ? "ACTIVE" : "EXPIRED";
  }

  AutraJson.JsonObject jsonAt(Instant now) {
    Map<String, AutraJson> fields = new LinkedHashMap<>();
    fields.put("id", AutraJson.text(address.id()));
    fields.put("type", AutraJson.text("IMMEDIATE"));
    fields.put("status", AutraJson.text(statusAt(now)));
    fields.put("accountUuid", AutraJson.text(address.account()));
    fields.put("txId", AutraJson.text(txId));
    fields.put("pixKey", AutraJson.text(pixKey));
    fields.put("amount", AutraJson.number(amount.toString()));
    fields.put("currency", AutraJson.text("BRL"));
    fields.put("qrCode", AutraJson.text(qrCode));
    fields.put("expirationSeconds", AutraJson.number(Long.toString(expirationSeconds)));
    fields.put("allowChange", AutraJson.flag(false));
    fields.put("createdAt", AutraJson.text(createdAt.toString()));
    fields.put("sentAt", AutraJson.text(createdAt.toString()));
    fields.put("expiresAt", AutraJson.text(expiresAt.toString()));
    return AutraJson.object(fields);
  }

  private Map<String, String> relatedObjects() {
    Map<String, String> related = new LinkedHashMap<>();
    related.put("accountId", address.owner());
    related.put("accountUuid", address.account());
    related.put("chargeId", address.id());
    related.put("txId", txId);
    related.put("expiresAt", expiresAt.toString());
    return related;
  }

  ProviderObjectState stateAt(Instant now) {
    return new ProviderObjectState(
        ProviderObjectIdentity.of(address.encoded()),
        KIND,
        statusAt(now),
        now.isBefore(expiresAt) ? NormalizedStatus.PROCESSING : NormalizedStatus.FAILED,
        Amount.of(amount.toString()),
        "BRL",
        Ledger.empty(),
        false,
        false,
        false,
        relatedObjects(),
        origin,
        now.isBefore(expiresAt) ? createdAt : expiresAt,
        new HostedSessionFacts.NotAnObjectAPayerFinishes());
  }
}
