package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ReadPixReversals {
  private ReadPixReversals() {}

  static AutraOperationResult listed(
      AutraApiCall call,
      PixBankingAccounts.Account account,
      PixReversals reversals,
      AutraCallContext context) {
    PixReversalQuery query;
    try {
      query = PixReversalQuery.parsed(call);
    } catch (BankingInputRejected invalidQuery) {
      return BankingAnswers.refused(
          400,
          invalidQuery.code(),
          invalidQuery.detail(),
          RefusalSubject.noObjectWasNamed("The Pix reversal listing is invalid."));
    }
    if (!account.accountUuid().equals(query.accountUuid())) {
      return BankingAnswers.noAccount();
    }
    List<AutraJson> items =
        reversals.ofAccount(context.testRunId(), context.accountId(), query.accountUuid()).stream()
            .filter(reversal -> query.admits(reversal, context.now()))
            .map(reversal -> (AutraJson) reversal.jsonAt(context.now()))
            .toList();
    Map<String, AutraJson> listing = new LinkedHashMap<>();
    listing.put("items", AutraJson.array(items));
    return AutraOperationResult.succeeded(null, AutraBody.of(200, AutraJson.object(listing)));
  }
}
