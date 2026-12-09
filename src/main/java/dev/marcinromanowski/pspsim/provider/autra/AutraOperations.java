package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.scenario.StoryKeyLifetime;
import dev.marcinromanowski.pspsim.kernel.spi.FailureCodes;
import dev.marcinromanowski.pspsim.kernel.spi.MatchFact;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderVocabulary;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringDeclarations;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraErrors;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.AutraPixCheckout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AutraOperations {

  private AutraOperations() {}

  static final String INITIALIZE = "POST /v1/acquiring/payments/initialize";

  static final String CARD_SESSION = "POST /v1/acquiring/card-sessions";

  static final String SALE = "POST /v1/acquiring/payments";

  static final String PRE_AUTHORIZATION = "POST /v1/acquiring/payments/pre-authorization";

  static final String CAPTURE = "POST /v1/acquiring/payments/{paymentId}/capture";

  static final String VOID = "POST /v1/acquiring/payments/{paymentId}/void";

  static final String THE_CARD_SESSION =
      "the hosted card session the call opens, which provider autra names by the"
          + " hostedCardSessionId it draws while answering and puts inside the hostedCardUrl a"
          + " payer opens: \"Curta duracao e uso unico\"";

  static final String THE_PAYMENT =
      "the payment the call is about, which provider autra draws a UUID for when the sale is"
          + " charged or the pre-authorization is taken and which the capture and the void of a"
          + " hold name in the path";

  static final String THE_ACQUIRING_SESSION =
      "the acquiring session this call opens, which provider autra names by the merchant's"
          + " documentId, because initialize carries that field and nothing else and the"
          + " transactionalToken it answers with does not exist until the call has been decided";

  private static List<ProviderOperation> operations() {
    List<ProviderOperation> operations =
        new ArrayList<>(
            List.of(
                new ProviderOperation(
                    CARD_SESSION,
                    Set.of(MatchFact.MERCHANT_ID),
                    THE_CARD_SESSION,
                    StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
                new ProviderOperation(
                    INITIALIZE,
                    Set.of(MatchFact.MERCHANT_ID),
                    THE_ACQUIRING_SESSION,
                    StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
                new ProviderOperation(
                    SALE,
                    Set.of(
                        MatchFact.MERCHANT_ID,
                        MatchFact.ORDER_ID,
                        MatchFact.AMOUNT,
                        MatchFact.CURRENCY,
                        MatchFact.PAYMENT_METHOD_ID),
                    THE_PAYMENT,
                    StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
                new ProviderOperation(
                    PRE_AUTHORIZATION,
                    Set.of(
                        MatchFact.MERCHANT_ID,
                        MatchFact.ORDER_ID,
                        MatchFact.AMOUNT,
                        MatchFact.CURRENCY,
                        MatchFact.PAYMENT_METHOD_ID),
                    THE_PAYMENT,
                    StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
                new ProviderOperation(
                    CAPTURE,
                    Set.of(MatchFact.MERCHANT_ID, MatchFact.PROVIDER_OBJECT_ID, MatchFact.AMOUNT),
                    THE_PAYMENT,
                    StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE),
                new ProviderOperation(
                    VOID,
                    Set.of(
                        MatchFact.MERCHANT_ID,
                        MatchFact.PROVIDER_OBJECT_ID,
                        MatchFact.AMOUNT,
                        MatchFact.CURRENCY),
                    THE_PAYMENT,
                    StoryKeyLifetime.AN_IDENTIFIER_THE_OBJECT_KEEPS_FOR_LIFE)));
    operations.addAll(AutraPixCheckout.operations());
    operations.addAll(AutraPixBanking.operations());
    return List.copyOf(operations);
  }

  static final ProviderVocabulary VOCABULARY =
      new ProviderVocabulary(
          AutraIdentity.AUTRA,
          operations(),
          Map.of(MatchFact.CUSTOMER_ID, AutraAcquiringDeclarations.NO_CUSTOMER),
          acquiringCodes(),
          AutraPixBanking.processingStates(),
          operationCodes());

  static FailureCodes acquiringCodes() {
    return new FailureCodes(AutraErrors.theCodesAScenarioMayName(), AutraErrors.DECLINE_CODES);
  }

  private static Map<String, FailureCodes> operationCodes() {
    Map<String, FailureCodes> codes = new LinkedHashMap<>();
    FailureCodes acquiring = acquiringCodes();
    for (ProviderOperation operation : operations()) {
      codes.put(operation.name(), acquiring);
    }
    for (ProviderOperation operation : AutraPixBanking.operations()) {
      codes.put(
          operation.name(),
          AutraPixBanking.scenarioFailureCodes(
              operation.name(), AutraErrors.THE_CODES_A_DECLINE_OF_THIS_CONTRACT_CARRIES));
    }
    return Map.copyOf(codes);
  }
}
