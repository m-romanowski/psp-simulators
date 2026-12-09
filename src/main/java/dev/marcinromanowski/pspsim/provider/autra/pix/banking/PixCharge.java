package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.money.Amount;
import dev.marcinromanowski.pspsim.kernel.money.Ledger;
import dev.marcinromanowski.pspsim.kernel.money.MonetaryOperation;
import dev.marcinromanowski.pspsim.kernel.money.OperationKind;
import dev.marcinromanowski.pspsim.kernel.spi.HostedSessionFacts;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectIdentity;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectKind;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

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
    ObjectOrigin origin,
    @Nullable PixReceipt receipt,
    List<PixReversal> reversals) {
  private static final ProviderObjectKind KIND =
      new ProviderObjectKind(
          "a Pix Banking charge",
          "An immediate Pix charge received into an Autra digital account.");
  private static final Comparator<PixReversal> LANDING_ORDER =
      Comparator.comparing(PixReversal::landsAt)
          .thenComparing(PixReversal::createdAt)
          .thenComparing(reversal -> reversal.address().id());

  PixCharge {
    reversals = List.copyOf(reversals);
  }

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
        origin,
        receipt,
        reversals);
  }

  String statusAt(Instant now) {
    return receipt != null ? "COMPLETED" : now.isBefore(expiresAt) ? "ACTIVE" : "EXPIRED";
  }

  PixCharge received(PixReceipt payment) {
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
        originalResponse,
        origin,
        payment,
        reversals);
  }

  PixCharge withReversals(List<PixReversal> landed) {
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
        originalResponse,
        origin,
        receipt,
        landed);
  }

  boolean payableAt(Instant now) {
    return receipt == null && now.isBefore(expiresAt);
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
    if (receipt != null) {
      related.put("endToEnd", receipt.endToEnd());
      related.put("paidAt", receipt.paidAt().toString());
      related.put("eventId", receipt.eventId());
    }
    return related;
  }

  List<PixReversal> refundedBy(Instant now) {
    return reversals.stream()
        .filter(reversal -> reversal.completedBy(now))
        .sorted(LANDING_ORDER)
        .toList();
  }

  private Ledger ledgerAt(PixReceipt paid, Instant now) {
    List<MonetaryOperation> operations = new ArrayList<>();
    operations.add(
        new MonetaryOperation(
            1,
            OperationKind.CAPTURE,
            Amount.of(amount.toString()),
            null,
            null,
            "RECEIVED",
            NormalizedStatus.SUCCEEDED,
            paid.paidAt()));
    for (PixReversal refund : refundedBy(now)) {
      operations.add(
          new MonetaryOperation(
              operations.size() + 1,
              OperationKind.REFUND,
              Amount.of(refund.amount().toPlainString()),
              null,
              refund.address().encoded(),
              PixReversalStatus.COMPLETED.name(),
              NormalizedStatus.SUCCEEDED,
              refund.landsAt()));
    }
    return new Ledger(operations);
  }

  NormalizedStatus normalizedAt(Instant now) {
    if (receipt == null) {
      return now.isBefore(expiresAt) ? NormalizedStatus.PROCESSING : NormalizedStatus.FAILED;
    }
    BigDecimal refunded =
        refundedBy(now).stream().map(PixReversal::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    if (refunded.signum() == 0) {
      return NormalizedStatus.SUCCEEDED;
    }
    return refunded.compareTo(amount) < 0
        ? NormalizedStatus.PARTIALLY_REFUNDED
        : NormalizedStatus.REFUNDED;
  }

  Instant updatedAt(Instant now) {
    if (receipt == null) {
      return now.isBefore(expiresAt) ? createdAt : expiresAt;
    }
    List<PixReversal> refunds = refundedBy(now);
    return refunds.isEmpty() ? receipt.paidAt() : refunds.getLast().landsAt();
  }

  ProviderObjectState stateAt(Instant now) {
    return new ProviderObjectState(
        ProviderObjectIdentity.of(address.encoded()),
        KIND,
        statusAt(now),
        normalizedAt(now),
        Amount.of(amount.toString()),
        "BRL",
        receipt == null ? Ledger.empty() : ledgerAt(receipt, now),
        false,
        false,
        false,
        relatedObjects(),
        origin,
        updatedAt(now),
        new HostedSessionFacts.AnObjectAPayerFinishes(
            address.owner(),
            new HostedSessionFacts.Party.NoPartyThisProviderPublishes(
                "A Pix Banking charge does not collect payer identity before payment."),
            PixBankingDeclarations.CREATE,
            createdAt,
            new HostedSessionFacts.Deadline.ItExpiresAt(expiresAt)));
  }
}
