package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface PixBankingAccounts {
  record Account(
      String accountUuid,
      String tenantId,
      @Nullable String userDocument,
      @Nullable String ownerId,
      Set<AutraIncubatingFeature> incubating) {
    static final String A_RETURN_CREDITED = "pix_reversal.received";

    private static final Set<String> REVERSAL_EVENTS =
        Set.of(PixReversalCompletedEvent.TYPE, A_RETURN_CREDITED);

    public Account {
      incubating = Set.copyOf(incubating);
    }

    boolean incubates(AutraIncubatingFeature feature) {
      return incubating.contains(feature);
    }

    boolean admitsAFilterNaming(String eventType) {
      return !REVERSAL_EVENTS.contains(eventType)
          || incubates(AutraIncubatingFeature.REVERSAL_EVENT_FILTER);
    }
  }

  Optional<Account> lock(TestRunId run, String accountId);
}
