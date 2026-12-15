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
    String endToEnd,
    BigDecimal amount,
    PixReversalReason reason,
    @Nullable String description,
    Instant createdAt,
    Instant landsAt,
    PixReversalStatus landsAs,
    PixReversalStatus readsBeforeLanding,
    @Nullable String lastError,
    boolean answeredCompleted,
    boolean released,
    ObjectOrigin origin) {
  private static final ProviderObjectKind KIND =
      new ProviderObjectKind(
          "a Pix Banking reversal",
          "A full or partial return of a received Pix Banking payment, debited from the Banking"
              + " account balance.");

  static final String NOT_CONFIRMED = "The outcome of this reversal is not confirmed yet.";

  PixReversalStatus statusAt(Instant now) {
    return landedBy(now) ? landsAs : readsBeforeLanding;
  }

  private boolean landedBy(Instant now) {
    return !now.isBefore(landsAt);
  }

  boolean completedBy(Instant now) {
    return statusAt(now) == PixReversalStatus.COMPLETED;
  }

  @Nullable OffsetDateTime releasedAtCreation() {
    return released ? createdAt.atOffset(ZoneOffset.UTC) : null;
  }

  boolean debitsTheStoredBalance() {
    return landsAs == PixReversalStatus.COMPLETED;
  }

  boolean holdsTheOriginalAt(Instant now) {
    return !released && (!landedBy(now) || landsAs.holdsTheOriginal());
  }

  boolean heldFromTheBalanceAt(Instant now) {
    return !debitsTheStoredBalance() && holdsTheOriginalAt(now);
  }

  AutraJson.JsonObject answeredJson() {
    return answeredCompleted
        ? json(PixReversalStatus.COMPLETED, true)
        : json(PixReversalStatus.ACCEPTED, false);
  }

  AutraJson.JsonObject jsonAt(Instant now) {
    return json(statusAt(now), landedBy(now));
  }

  private @Nullable String lastErrorReadWhile(boolean landed) {
    return landed ? lastError : NOT_CONFIRMED;
  }

  private Instant failedAtReadWhile(boolean landed) {
    return landed ? landsAt : createdAt;
  }

  private AutraJson.JsonObject json(PixReversalStatus status, boolean landed) {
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
      fields.put("lastError", AutraJson.text(String.valueOf(lastErrorReadWhile(landed))));
    }
    fields.put("createdAt", AutraJson.text(createdAt.toString()));
    if (status == PixReversalStatus.COMPLETED) {
      fields.put("completedAt", AutraJson.text(landsAt.toString()));
    }
    if (status.failed()) {
      fields.put("failedAt", AutraJson.text(failedAtReadWhile(landed).toString()));
    }
    return AutraJson.object(fields);
  }

  private Map<String, String> relatedObjects(PixReversalStatus status, boolean landed) {
    Map<String, String> related = new LinkedHashMap<>();
    related.put("accountId", address.owner());
    related.put("accountUuid", address.account());
    related.put("reversalId", address.id());
    related.put("businessKey", businessKey);
    related.put("endToEnd", endToEnd);
    related.put("originalCharge", original.encoded());
    related.put("originalBusinessKey", originalBusinessKey);
    related.put("originalEndToEnd", originalEndToEnd);
    related.put("reason", reason.name());
    related.put("createdAt", createdAt.toString());
    if (status.failed()) {
      related.put("lastError", String.valueOf(lastErrorReadWhile(landed)));
    }
    return related;
  }

  ProviderObjectState stateAt(Instant now) {
    PixReversalStatus status = statusAt(now);
    boolean landed = landedBy(now);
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
        relatedObjects(status, landed),
        origin,
        landed ? landsAt : createdAt);
  }
}
