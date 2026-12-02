package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

final class PixCheckoutOrigination {
  private final PixCheckoutAccounts accounts;
  private final PixCheckoutSessions sessions;
  private final CreatePixCheckout checkout;
  private final SimulatorClock clock;

  PixCheckoutOrigination(
      PixCheckoutAccounts accounts,
      PixCheckoutSessions sessions,
      CreatePixCheckout checkout,
      SimulatorClock clock) {
    this.accounts = accounts;
    this.sessions = sessions;
    this.checkout = checkout;
    this.clock = clock;
  }

  OriginationOutcome originate(OriginationRequest request) {
    Optional<AutraAcquiringAccount> account =
        accounts.find(request.testRunId(), request.accountId());
    if (account.isEmpty()) {
      return new OriginationOutcome.NoSuchAccount();
    }
    AutraCallContext context =
        new AutraCallContext(
            request.testRunId(),
            request.accountId(),
            clock.now(request.testRunId()),
            request.askedBy());
    String token = sessions.openForControl(context, account.get());
    AutraOperationResult result =
        checkout.handle(
            callOf(request, account.get(), token),
            Map.of(),
            context.testRunId(),
            account.get(),
            context.now(),
            context.origin());
    return AutraAcquiringOutcomes.outcomeOf(
        result, () -> PixCheckoutDeclarations.ORIGINATION.whatItLeavesBehind());
  }

  static AutraApiCall callOf(
      OriginationRequest request, AutraAcquiringAccount merchant, String transactionalToken) {
    Map<String, AutraJson> body = new LinkedHashMap<>();
    body.put(AutraFields.TRANSACTIONAL_TOKEN, AutraJson.text(transactionalToken));
    body.put(AutraFields.DOCUMENT_ID, AutraJson.text(merchant.documentId()));
    body.put(
        AutraFields.AMOUNT, AutraJson.numberOrText(request.value(AutraFields.AMOUNT).orElse("0")));
    body.put(AutraFields.CURRENCY, AutraJson.text(request.value(AutraFields.CURRENCY).orElse("")));
    request
        .value(AutraFields.DESCRIPTION)
        .ifPresent(description -> body.put(AutraFields.DESCRIPTION, AutraJson.text(description)));
    request
        .value(AutraFields.ORDER_ID)
        .ifPresent(orderId -> body.put(AutraFields.ORDER_ID, AutraJson.text(orderId)));
    return AutraApiCall.of(
        "POST",
        AutraPixCheckout.CHECKOUT_PATH,
        Map.of(),
        Map.of(),
        AutraJsonWriter.toText(AutraJson.object(body)));
  }
}
