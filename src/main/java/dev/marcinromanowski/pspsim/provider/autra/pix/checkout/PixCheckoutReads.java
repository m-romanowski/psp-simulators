package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.HostedSessionFacts;
import dev.marcinromanowski.pspsim.kernel.spi.PlacedProviderObject;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectIdentity;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringDeclarations;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraMoments;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class PixCheckoutReads {
  private final AutraPixPayments payments;

  PixCheckoutReads(AutraPixPayments payments) {
    this.payments = payments;
  }

  Optional<ProviderObjectState> state(TestRunId run, String id, Instant now) {
    return payments.findById(run, id).map(pix -> stateOfPix(pix, now));
  }

  List<ProviderObjectState> states(TestRunId run, List<String> ids, Instant now) {
    List<ProviderObjectState> states = new ArrayList<>();
    for (AutraPixPayment pix : payments.allById(run, ids)) {
      states.add(stateOfPix(pix, now));
    }
    return List.copyOf(states);
  }

  List<PlacedProviderObject> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit, Instant now) {
    List<PlacedProviderObject> placed = new ArrayList<>();
    for (ArrivalOf<AutraPixPayment> arrived : payments.newestFirst(run, after, limit)) {
      AutraPixPayment pix = arrived.row();
      placed.add(
          new PlacedProviderObject(
              new ProviderObjectCursor(arrived.arrival(), pix.pixId()), stateOfPix(pix, now)));
    }
    return List.copyOf(placed);
  }

  private static ProviderObjectState stateOfPix(AutraPixPayment pix, Instant now) {
    return new ProviderObjectState(
        ProviderObjectIdentity.of(pix.pixId()),
        PixCheckoutDeclarations.A_PIX_CHECKOUT,
        pix.statusAt(now),
        pix.normalizedStatusAt(now),
        pix.amount(),
        pix.currency(),
        pix.ledgerAt(now),
        false,
        false,
        false,
        relatedObjectsOfPix(pix),
        pix.origin(),
        pix.updatedAt(),
        sessionFactsOfPix(pix));
  }

  private static HostedSessionFacts sessionFactsOfPix(AutraPixPayment pix) {
    return new HostedSessionFacts.AnObjectAPayerFinishes(
        pix.accountId(),
        new HostedSessionFacts.Party.NoPartyThisProviderPublishes(
            AutraAcquiringDeclarations.NO_CUSTOMER),
        PixCheckoutDeclarations.PIX_CHECKOUT,
        pix.createdAt(),
        new HostedSessionFacts.Deadline.ItExpiresAt(pix.expiresAt()));
  }

  private static Map<String, String> relatedObjectsOfPix(AutraPixPayment pix) {
    Map<String, String> related = new LinkedHashMap<>();
    related.put("merchantId", pix.accountId());
    related.put(AutraFields.DOCUMENT_ID, pix.documentId());
    related.put(AutraFields.QR_CODE, pix.qrCode());
    related.put(AutraFields.EXPIRES_AT, AutraMoments.asAutraWritesIt(pix.expiresAt()));
    related.put(AutraFields.SLUG, pix.slug());
    related.put(AutraFields.MUID, pix.muid());
    String orderId = pix.orderId();
    if (orderId != null) {
      related.put(AutraFields.ORDER_ID, orderId);
    }
    String description = pix.description();
    if (description != null) {
      related.put(AutraFields.DESCRIPTION, description);
    }
    return related;
  }
}
