package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.money.Amount;
import dev.marcinromanowski.pspsim.kernel.money.Ledger;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectIdentity;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectKind;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

record PixReversal(
    TestRunId run,
    PixReversalAddress address,
    PixChargeAddress original,
    String originalBusinessKey,
    String originalEndToEnd,
    String businessKey,
    BigDecimal amount,
    PixReversalReason reason,
    @Nullable String description,
    Instant createdAt,
    Instant landsAt,
    PixReversalStatus landsAs,
    @Nullable String lastError,
    boolean released,
    String fingerprint,
    String originalResponse,
    ObjectOrigin origin) {
  private static final ProviderObjectKind KIND =
      new ProviderObjectKind(
          "a Pix Banking reversal",
          "A full or partial return of a received Pix Banking payment, debited from the Banking"
              + " account balance.");

  PixReversal withOriginalResponse(String response) {
    return new PixReversal(
        run,
        address,
        original,
        originalBusinessKey,
        originalEndToEnd,
        businessKey,
        amount,
        reason,
        description,
        createdAt,
        landsAt,
        landsAs,
        lastError,
        released,
        fingerprint,
        response,
        origin);
  }

  PixReversalStatus statusAt(Instant now) {
    return now.isBefore(landsAt) ? PixReversalStatus.ACCEPTED : landsAs;
  }

  boolean completedBy(Instant now) {
    return statusAt(now) == PixReversalStatus.COMPLETED;
  }

  boolean rejectedAtSubmission() {
    return landsAs == PixReversalStatus.FAILED && landsAt.equals(createdAt);
  }

  @Nullable OffsetDateTime releasedAtCreation() {
    return released ? createdAt.atOffset(ZoneOffset.UTC) : null;
  }

  boolean debitsTheStoredBalance() {
    return landsAs == PixReversalStatus.COMPLETED;
  }

  boolean holdsTheOriginalAt(Instant now) {
    return !released && statusAt(now).holdsTheOriginal();
  }

  boolean heldFromTheBalanceAt(Instant now) {
    return !debitsTheStoredBalance() && holdsTheOriginalAt(now);
  }

  AutraJson.JsonObject acceptedJson() {
    return json(PixReversalStatus.ACCEPTED);
  }

  AutraJson.JsonObject jsonAt(Instant now) {
    return json(statusAt(now));
  }

  private AutraJson.JsonObject json(PixReversalStatus status) {
    Map<String, AutraJson> fields = new LinkedHashMap<>();
    fields.put("id", AutraJson.text(address.id()));
    fields.put("accountUuid", AutraJson.text(address.account()));
    fields.put("originalBusinessKey", AutraJson.text(originalBusinessKey));
    fields.put("businessKey", AutraJson.text(businessKey));
    fields.put("amount", AutraJson.number(amount.toPlainString()));
    fields.put("currency", AutraJson.text("BRL"));
    fields.put("reason", AutraJson.text(reason.name()));
    fields.put("dockReasonCode", AutraJson.text(reason.dockReasonCode()));
    fields.put("status", AutraJson.text(status.name()));
    if (description != null) {
      fields.put("description", AutraJson.text(description));
    }
    if (status.failed()) {
      fields.put("lastError", AutraJson.text(String.valueOf(lastError)));
    }
    fields.put("createdAt", AutraJson.text(createdAt.toString()));
    if (status == PixReversalStatus.COMPLETED) {
      fields.put("completedAt", AutraJson.text(landsAt.toString()));
    }
    if (status.failed()) {
      fields.put("failedAt", AutraJson.text(landsAt.toString()));
    }
    return AutraJson.object(fields);
  }

  private Map<String, String> relatedObjects(PixReversalStatus status) {
    Map<String, String> related = new LinkedHashMap<>();
    related.put("accountId", address.owner());
    related.put("accountUuid", address.account());
    related.put("reversalId", address.id());
    related.put("businessKey", businessKey);
    related.put("originalCharge", original.encoded());
    related.put("originalBusinessKey", originalBusinessKey);
    related.put("originalEndToEnd", originalEndToEnd);
    related.put("reason", reason.name());
    related.put("createdAt", createdAt.toString());
    if (status.failed()) {
      related.put("lastError", String.valueOf(lastError));
    }
    return related;
  }

  ProviderObjectState stateAt(Instant now) {
    PixReversalStatus status = statusAt(now);
    return new ProviderObjectState(
        ProviderObjectIdentity.of(address.encoded()),
        KIND,
        status.name(),
        status.normalized(),
        Amount.of(amount.toPlainString()),
        "BRL",
        Ledger.empty(),
        false,
        false,
        false,
        relatedObjects(status),
        origin,
        status == PixReversalStatus.ACCEPTED ? createdAt : landsAt);
  }
}
