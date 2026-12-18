package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeyLifetime;
import dev.marcinromanowski.pspsim.kernel.spi.AFieldATesterFillsIn;
import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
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
import java.util.ArrayList;
import java.util.Arrays;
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
  static final String PIX_KEY = "pixKey";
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
      "an uppercase letter followed by at most 63 uppercase letters, digits or underscores that is not one of the codes the acquiring operations decline with, which the reversal lands FAILED or REJECTED with as lastError. TERMINAL_FAILURE with REVERSAL_REJECTED is the exception. When no other refusal applies, such a rule answers HTTP 422 REVERSAL_REJECTED and stores the reversal FAILED and released, with lastError \"The reversal was rejected at submission.\" It is never debited, holds no money and sends no pix_reversal.completed. A repeat of its key that passes validation and names the same account answers 200 with that reversal as it stands, unless a rule answers instead of the operation or faults its answer. PROCESSING_THEN_TERMINAL lands REVERSAL_REJECTED as FAILED after settlesAfterMs, like any other code. Autra publishes lastError as free text with no list of values, so this shape is a simulator decision. A rule that fails a reversal names this operation, because a rule naming no operation is judged by the acquiring codes, which the reversal never answers";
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
              AFieldATesterFillsIn.theValuesThisTestRunHasAlreadyProduced(
                  PIX_KEY,
                  "active EVP key",
                  true,
                  "An EVP key registered on the selected banking account. The values suggested are"
                      + " the ACTIVE keys this test run holds on the selected account, and any"
                      + " other key is still sent for Autra to judge. Autra refuses one that is not"
                      + " active on the account with INVALID_PIX_KEY."),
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
  static final DeclaredOrigination REVERSAL_ORIGINATION =
      new DeclaredOrigination(
          REVERSE,
          "Start a Pix Banking reversal",
          "A Pix Banking reversal in BRL on the selected account, returning all or part of a payment that account received. When a TERMINAL_FAILURE scenario names REVERSAL_REJECTED, or the balance or what remains of that payment cannot cover the amount, this simulator rejects the reversal at submission: Autra answers 422 REVERSAL_REJECTED and the reversal is stored FAILED, holding nothing and never debited. Autra may instead refuse a reversal above what remains during processing, which this simulator does not do. Otherwise Autra answers it ACCEPTED, and a later read shows where it lands: COMPLETED at acceptance unless a scenario of this test run holds it or refuses it. A fixed-success scenario answers it COMPLETED instead, which is its confirmation, so no pix_reversal.completed follows. A settling scenario that faults its answer reads it FAILED, its outcome not confirmed yet, until it lands COMPLETED, or FAILED with the code the scenario names. The balance loses the amount at acceptance when an accepted reversal lands COMPLETED, holds the amount back until an accepted reversal that lands FAILED has landed and then releases it, and is unchanged by a reversal that lands REJECTED. Repeating a key a reversal holds, with a request that passes validation and names the same account, whatever the rest of it says, answers 200 with that reversal as it stands now, unless a rule answers instead of the operation or faults its answer, and executes nothing again, so a rejected reversal reads FAILED.",
          new ThePayerStep.NoPageThisSimulatorServes(
              "Nothing waits for a payer here. Autra returns the money to the payer's bank, so a"
                  + " reversal has no page and no payer step at all."),
          List.of(
              AFieldATesterFillsIn.theValuesThisTestRunHasAlreadyProduced(
                  PixReversalRequest.END_TO_END,
                  "endToEnd of the received payment",
                  true,
                  "The endToEnd of a payment the selected banking account received. The values"
                      + " suggested are the paid charges this test run holds on the selected"
                      + " account, and any other endToEnd is still sent for Autra to judge. Autra"
                      + " refuses one the account did not receive with ORIGINAL_NOT_FOUND."),
              AFieldATesterFillsIn.typed(
                  "amount",
                  "amount to return in BRL",
                  true,
                  "A positive decimal amount in BRL units, with at most 10 integer digits and 2"
                      + " decimal places. The reversals of one payment sum to at most its amount.",
                  "5.00"),
              AFieldATesterFillsIn.chosenFrom(
                  "reason",
                  "reason",
                  true,
                  "Why the money is returned. REFUND closes 90 days after the payment, the MED"
                      + " reasons 80 days after it, and WITHDRAW_ERROR never closes.",
                  Arrays.stream(PixReversalReason.values())
                      .map(
                          reason ->
                              new AValueAFieldOffers(
                                  reason.name(), "dockReasonCode " + reason.dockReasonCode()))
                      .toList()),
              AFieldATesterFillsIn.typed(
                  "description", "description", false, "Free text kept on the reversal.", null),
              AFieldATesterFillsIn.aValueTheStoredObjectHolds(
                  PixReversalRequest.KEY_FIELD,
                  "idempotency key",
                  false,
                  "At most 255 characters, kept as businessKey. Left empty, Autra generates a UUID"
                      + " v4. A key a reversal already holds returns that reversal as it stands"
                      + " now, whatever the other valid fields say.")));
  static final List<DeclaredOrigination> ORIGINATIONS = List.of(ORIGINATION, REVERSAL_ORIGINATION);

  private PixBankingDeclarations() {}

  static boolean originates(String startedAs) {
    return ORIGINATIONS.stream().anyMatch(way -> way.name().equals(startedAs));
  }

  static DeclaredOrigination wayOf(OriginationRequest request) {
    return ORIGINATIONS.stream()
        .filter(way -> way.name().equals(request.startedAs()))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "Pix Banking declares no way of starting named " + request.startedAs()));
  }

  static List<AValueAFieldOffers> thePaymentsReceived(List<PixCharge> charges) {
    List<AValueAFieldOffers> received = new ArrayList<>();
    for (PixCharge charge : charges) {
      PixReceipt receipt = charge.receipt();
      if (receipt != null) {
        received.add(
            new AValueAFieldOffers(
                receipt.endToEnd(),
                charge.amount().toPlainString()
                    + " BRL received by "
                    + charge.address().account()
                    + ", txId "
                    + charge.txId()));
      }
    }
    return List.copyOf(received);
  }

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

  static AutraApiCall reversalCallOf(
      OriginationRequest request, PixBankingAccounts.Account account) {
    Map<String, AutraJson> body = new LinkedHashMap<>();
    body.put("accountUuid", AutraJson.text(account.accountUuid()));
    body.put(
        PixReversalRequest.END_TO_END,
        AutraJson.text(request.value(PixReversalRequest.END_TO_END).orElse("")));
    body.put("amount", AutraJson.numberOrText(request.value("amount").orElse("")));
    body.put("reason", AutraJson.text(request.value("reason").orElse("")));
    request.value("description").ifPresent(value -> body.put("description", AutraJson.text(value)));
    request
        .value(PixReversalRequest.KEY_FIELD)
        .ifPresent(value -> body.put(PixReversalRequest.KEY_FIELD, AutraJson.text(value)));
    return AutraApiCall.of(
        "POST",
        AutraPixBanking.REVERSALS_PATH,
        Map.of(),
        Map.of(),
        AutraJsonWriter.toText(AutraJson.object(body)));
  }

  static OriginationOutcome outcomeOf(AutraOperationResult result, DeclaredOrigination way) {
    if (result.outcome() == ProviderOutcome.UNKNOWN) {
      return new OriginationOutcome.AnsweredByAScenarioInstead(String.valueOf(result.scenarioId()));
    }
    if (result.outcome() == ProviderOutcome.SUCCESS) {
      return new OriginationOutcome.Originated(
          String.valueOf(result.providerObjectId()), way.whatItLeavesBehind(), result.scenarioId());
    }
    return new OriginationOutcome.RefusedByTheProvider(
        BankingAnswers.inItsOwnWords(result), result.scenarioId(), result.providerObjectId());
  }
}
