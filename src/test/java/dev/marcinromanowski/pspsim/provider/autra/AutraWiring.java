package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.DeliveryShaping;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectKind;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.OutsideAnyUnitOfWork;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.AcknowledgementPolicy;
import dev.marcinromanowski.pspsim.kernel.webhook.InMemoryWebhookDeliveries;
import dev.marcinromanowski.pspsim.kernel.webhook.MerchantResponse;
import dev.marcinromanowski.pspsim.kernel.webhook.RetryPlan;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.AutraPixCheckout;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutCallbackConfiguration;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutFixture;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class AutraWiring {

  static final String PUBLIC_BASE_URL = "https://simulator.test";

  private AutraWiring() {}

  public static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now) {
    return api(
        merchants,
        sessions,
        payments,
        exchanges,
        audit,
        defaultRun,
        now,
        new ScenarioEngine(new InMemoryScenarioRules()));
  }

  public static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios) {
    return api(
        merchants,
        sessions,
        payments,
        exchanges,
        audit,
        defaultRun,
        now,
        scenarios,
        new AutraDoubles.Runs(defaultRun));
  }

  public static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios,
      AutraDoubles.Runs runs) {
    return api(
        merchants,
        sessions,
        payments,
        exchanges,
        new PixCheckoutFixture(),
        audit,
        defaultRun,
        now,
        scenarios,
        runs);
  }

  public static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      PixCheckoutFixture pixPayments,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios,
      AutraDoubles.Runs runs) {
    return api(
        merchants,
        sessions,
        payments,
        exchanges,
        pixPayments,
        new AutraDoubles.CardSessions(),
        audit,
        defaultRun,
        now,
        scenarios,
        runs);
  }

  public static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      PixCheckoutFixture pixPayments,
      AutraCardSessions cardSessions,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios,
      AutraDoubles.Runs runs) {
    IdGenerator ids = new AutraDoubles.CountingIds();
    return new AutraApi(
        new AutraApiExecution(
            merchants,
            sessions,
            runs,
            audit,
            AutraDoubles.clockAt(now),
            ids,
            defaultRun,
            new IssueAccessToken(sessions, ids)),
        new OpenAcquiringSession(sessions, ids, scenarios),
        new OpenCardSession(cardSessions, ids, scenarios, PUBLIC_BASE_URL),
        new ChargeStoredCard(
            payments,
            exchanges,
            sessions,
            new AutraStoredCards(
                cardSessions, AutraDoubles.fixturesHoldingTheExamplePair(defaultRun)),
            ids,
            scenarios),
        new PreAuthorize(
            payments,
            exchanges,
            sessions,
            new AutraStoredCards(
                cardSessions, AutraDoubles.fixturesHoldingTheExamplePair(defaultRun)),
            ids,
            scenarios),
        new CaptureHold(payments, exchanges, scenarios),
        new ReverseOrRelease(payments, exchanges, scenarios),
        pixCheckout(
            merchants,
            sessions,
            pixPayments,
            ids,
            scenarios,
            AutraDoubles.clockAt(now),
            new AutraPixCheckoutCallbackSettings(merchants, new AutraDoubles.Accounts()),
            dispatcher(audit, now),
            new RecordedUnitsOfWork()),
        new LookUpPayment(payments),
        new ListPayments(payments));
  }

  static AutraPixCheckout pixCheckout(
      AutraMerchants merchants,
      AutraSessions sessions,
      PixCheckoutFixture payments,
      IdGenerator ids,
      ScenarioEngine scenarios,
      SimulatorClock clock,
      PixCheckoutCallbackConfiguration configuration,
      WebhookDispatcher dispatcher,
      UnitOfWork unitOfWork) {
    return payments.facade(
        new AutraPixCheckoutAccounts(merchants),
        new AutraPixCheckoutSessions(sessions, new OpenAcquiringSession(sessions, ids, scenarios)),
        configuration,
        dispatcher,
        ids,
        scenarios,
        clock,
        unitOfWork);
  }

  public static AutraAcquiringAccount account(
      TestRunId run, String accountId, String documentId, Map<String, String> configuration) {
    return AutraDoubles.merchant(run, accountId, documentId, configuration).acquiringAccount();
  }

  public static ProviderObjectKind cardSessionKind() {
    return AutraObjectKinds.ofACardSession();
  }

  public static PixCheckoutCallbackConfiguration callbackConfiguration(
      AutraDoubles.Merchants merchants, AutraDoubles.Accounts accounts) {
    return new AutraPixCheckoutCallbackSettings(merchants, accounts);
  }

  public static AcknowledgementPolicy callbackAcknowledgement() {
    return new AutraCallbackAcknowledgement();
  }

  private static WebhookDispatcher dispatcher(AuditTrail audit, Instant now) {
    WebhookDispatcher dispatcher =
        new WebhookDispatcher(
            new InMemoryWebhookDeliveries(),
            (url, payload) -> new MerchantResponse.Answered(200, ""),
            audit,
            AutraDoubles.clockAt(now),
            new AutraDoubles.CountingIds(),
            new RetryPlan(List.of(Duration.ZERO)),
            new DeliveryShaping(new InMemoryScenarioRules()),
            List.of(new AutraCallbackAcknowledgement()),
            List.of(),
            OutsideAnyUnitOfWork.RUNS_AT_ONCE);
    return dispatcher;
  }
}
