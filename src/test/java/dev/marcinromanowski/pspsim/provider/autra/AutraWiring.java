package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.DeliveryShaping;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.OutsideAnyUnitOfWork;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.InMemoryWebhookDeliveries;
import dev.marcinromanowski.pspsim.kernel.webhook.MerchantResponse;
import dev.marcinromanowski.pspsim.kernel.webhook.RetryPlan;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

final class AutraWiring {

  static final String PUBLIC_BASE_URL = "https://simulator.test";

  private AutraWiring() {}

  static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now) {
    return api(
        merchants,
        sessions,
        payments,
        audit,
        defaultRun,
        now,
        new ScenarioEngine(new InMemoryScenarioRules()));
  }

  static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios) {
    return api(
        merchants,
        sessions,
        payments,
        audit,
        defaultRun,
        now,
        scenarios,
        new AutraDoubles.Runs(defaultRun));
  }

  static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios,
      AutraDoubles.Runs runs) {
    return api(
        merchants,
        sessions,
        payments,
        new AutraDoubles.PixPayments(),
        audit,
        defaultRun,
        now,
        scenarios,
        runs);
  }

  static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraPixPayments pixPayments,
      AuditTrail audit,
      TestRunId defaultRun,
      Instant now,
      ScenarioEngine scenarios,
      AutraDoubles.Runs runs) {
    return api(
        merchants,
        sessions,
        payments,
        pixPayments,
        new AutraDoubles.CardSessions(),
        audit,
        defaultRun,
        now,
        scenarios,
        runs);
  }

  static AutraApi api(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraPixPayments pixPayments,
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
            sessions,
            new AutraStoredCards(
                cardSessions, AutraDoubles.fixturesHoldingTheExamplePair(defaultRun)),
            ids,
            scenarios),
        new PreAuthorize(
            payments,
            sessions,
            new AutraStoredCards(
                cardSessions, AutraDoubles.fixturesHoldingTheExamplePair(defaultRun)),
            ids,
            scenarios),
        new CaptureHold(payments, scenarios),
        new ReverseOrRelease(payments, scenarios),
        pixCheckout(
            merchants,
            sessions,
            pixPayments,
            ids,
            scenarios,
            AutraDoubles.clockAt(now),
            callbacks(merchants, pixPayments, audit, now),
            new RecordedUnitsOfWork()),
        new LookUpPayment(payments),
        new ListPayments(payments));
  }

  static AutraPixCheckout pixCheckout(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPixPayments payments,
      IdGenerator ids,
      ScenarioEngine scenarios,
      SimulatorClock clock,
      AutraCallbacks callbacks,
      UnitOfWork unitOfWork) {
    PixCheckoutSessions port =
        new AutraPixCheckoutSessions(sessions, new OpenAcquiringSession(sessions, ids, scenarios));
    CreatePixCheckout checkout = new CreatePixCheckout(payments, port, ids, scenarios);
    return new AutraPixCheckout(
        port,
        checkout,
        new PixCheckoutOrigination(new AutraPixCheckoutAccounts(merchants), port, checkout, clock),
        new PixCheckoutReads(payments),
        payments,
        new CompletePixPayment(payments, callbacks, unitOfWork),
        new SettlePixPayment(payments, callbacks, unitOfWork),
        callbacks);
  }

  private static AutraCallbacks callbacks(
      AutraMerchants merchants, AutraPixPayments payments, AuditTrail audit, Instant now) {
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
    return new AutraCallbacks(
        payments,
        new AutraPixCheckoutCallbackSettings(merchants, new AutraDoubles.Accounts()),
        dispatcher,
        new AutraDoubles.CountingIds());
  }
}
