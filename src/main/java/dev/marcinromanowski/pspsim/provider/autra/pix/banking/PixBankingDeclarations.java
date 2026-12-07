package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeyLifetime;
import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.FailureCodes;
import dev.marcinromanowski.pspsim.kernel.spi.MatchFact;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.spi.ProcessingStates;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.spi.ThePayerStep;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class PixBankingDeclarations {
  static final String CREATE = "POST " + AutraPixBanking.IMMEDIATE_PATH;
  static final String PAY = "POST " + AutraPixBanking.PAYER_PATH;
  static final String GET = "GET " + AutraPixBanking.CHARGE_PATH;
  static final String REVERSE = "POST " + AutraPixBanking.REVERSALS_PATH;
  private static final String FLOW =
      "The Pix Banking charge scoped by simulator account, banking account and idempotencyKey.";
  private static final String REVERSAL_FLOW =
      "The Pix Banking reversal scoped by simulator account, banking account and businessKey.";
  static final FailureCodes CODES =
      new FailureCodes(
          "(?!)",
          "Pix Banking charge scenarios offer fixed success and transport faults. Business refusals follow request validation.");
  static final String REVERSAL_SHAPE = "[A-Z][A-Z0-9_]{0,63}";
  static final String REVERSAL_CODES =
      "an uppercase letter followed by at most 63 uppercase letters, digits or underscores that is not one of the codes the acquiring operations decline with, which the reversal lands FAILED or REJECTED with as lastError. Autra publishes lastError as free text with no list of values, so this shape is a simulator decision. A rule that fails a reversal names this operation, because a rule naming no operation is judged by the acquiring codes, which the reversal never answers";
  static final ProcessingStates PROCESSING = ProcessingStates.onTheseOperations(REVERSE);
  static final List<ProviderOperation> OPERATIONS =
      List.of(
          new ProviderOperation(
              CREATE,
              Set.of(MatchFact.MERCHANT_ID, MatchFact.AMOUNT, MatchFact.CURRENCY),
              FLOW,
              StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
          new ProviderOperation(
              GET,
              Set.of(
                  MatchFact.MERCHANT_ID,
                  MatchFact.PROVIDER_OBJECT_ID,
                  MatchFact.AMOUNT,
                  MatchFact.CURRENCY),
              FLOW,
              StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
          new ProviderOperation(
              PAY,
              Set.of(
                  MatchFact.MERCHANT_ID,
                  MatchFact.PROVIDER_OBJECT_ID,
                  MatchFact.AMOUNT,
                  MatchFact.CURRENCY),
              FLOW,
              StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
          new ProviderOperation(
              REVERSE,
              Set.of(MatchFact.MERCHANT_ID, MatchFact.AMOUNT, MatchFact.CURRENCY),
              REVERSAL_FLOW,
              StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE));
  static final DeclaredOrigination ORIGINATION =
      new DeclaredOrigination(
          CREATE,
          "Start a Pix Banking charge",
          "An ACTIVE immediate charge in BRL on the selected account. Repeating the same key and validated data returns the original charge. A different payload under that key is refused with IDEMPOTENCY_CONFLICT.",
          new ThePayerStep.APageThisSimulatorServes(AutraPixBanking.PAYER_PATH),
          List.of(
              AFieldATesterFillsIn.typed(
                  "pixKey",
                  "active EVP key",
                  true,
                  "An EVP key registered on the selected banking account.",
                  null),
              AFieldATesterFillsIn.typed(
                  "amount",
                  "amount in BRL",
                  true,
                  "A positive decimal amount in BRL units, with at most 10 integer digits and 2"
                      + " decimal places.",
                  "20.00"),
              AFieldATesterFillsIn.typed(
                  "idempotencyKey",
                  "idempotency key",
                  true,
                  "26 to 35 ASCII letters and digits. The charge uses this value as txId.",
                  "ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
              AFieldATesterFillsIn.typed(
                  "expirationSeconds",
                  "expires after, in seconds",
                  false,
                  "A positive integer. Left empty, the charge expires after 86400 seconds.",
                  "86400")));

  private PixBankingDeclarations() {}

  static FailureCodes codesOf(String operation, List<String> acquiring) {
    return REVERSE.equals(operation) ? reversalCodesBeside(acquiring) : CODES;
  }

  static FailureCodes reversalCodesBeside(List<String> acquiring) {
    return new FailureCodes(
        "(?!(?:"
            + acquiring.stream().map(Pattern::quote).collect(Collectors.joining("|"))
            + ")$)"
            + REVERSAL_SHAPE,
        REVERSAL_CODES);
  }

  static AutraApiCall callOf(OriginationRequest request, PixBankingAccounts.Account account) {
    Map<String, AutraJson> body = new LinkedHashMap<>();
    body.put("accountUuid", AutraJson.text(account.accountUuid()));
    body.put("pixKey", AutraJson.text(request.value("pixKey").orElse("")));
    body.put("amount", AutraJson.numberOrText(request.value("amount").orElse("")));
    body.put("idempotencyKey", AutraJson.text(request.value("idempotencyKey").orElse("")));
    request
        .value("expirationSeconds")
        .ifPresent(value -> body.put("expirationSeconds", AutraJson.numberOrText(value)));
    return AutraApiCall.of(
        "POST",
        AutraPixBanking.IMMEDIATE_PATH,
        Map.of(),
        Map.of(),
        AutraJsonWriter.toText(AutraJson.object(body)));
  }

  static OriginationOutcome outcomeOf(AutraOperationResult result) {
    if (result.outcome() == ProviderOutcome.UNKNOWN) {
      return new OriginationOutcome.AnsweredByAScenarioInstead(String.valueOf(result.scenarioId()));
    }
    if (result.outcome() == ProviderOutcome.SUCCESS) {
      return new OriginationOutcome.Originated(
          String.valueOf(result.providerObjectId()),
          ORIGINATION.whatItLeavesBehind(),
          result.scenarioId());
    }
    return new OriginationOutcome.RefusedByTheProvider(
        "Autra Banking answered HTTP " + result.body().httpStatus() + ": " + result.body().text(),
        result.scenarioId());
  }
}
