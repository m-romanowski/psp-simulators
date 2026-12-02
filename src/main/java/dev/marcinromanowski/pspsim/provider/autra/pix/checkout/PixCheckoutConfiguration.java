package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class PixCheckoutConfiguration {

  @Bean
  AutraPixPayments autraPixPayments(JdbcClient jdbc) {
    return new JdbcAutraPixPayments(jdbc);
  }

  @Bean
  AutraPixCheckout autraPixCheckout(
      PixCheckoutAccounts accounts,
      PixCheckoutSessions sessions,
      AutraPixPayments payments,
      CreatePixCheckout checkout,
      CompletePixPayment completion,
      SettlePixPayment settlement,
      AutraCallbacks callbacks,
      SimulatorClock clock) {
    return new AutraPixCheckout(
        sessions,
        checkout,
        new PixCheckoutOrigination(accounts, sessions, checkout, clock),
        new PixCheckoutReads(payments),
        payments,
        completion,
        settlement,
        callbacks);
  }

  @Bean
  AutraCallbacks autraCallbacks(
      AutraPixPayments pixPayments,
      PixCheckoutCallbackConfiguration configuration,
      WebhookDispatcher dispatcher,
      IdGenerator ids) {
    return new AutraCallbacks(pixPayments, configuration, dispatcher, ids);
  }

  @Bean
  CreatePixCheckout autraCreatePixCheckout(
      AutraPixPayments pixPayments,
      PixCheckoutSessions sessions,
      IdGenerator ids,
      ScenarioEngine scenarios) {
    return new CreatePixCheckout(pixPayments, sessions, ids, scenarios);
  }

  @Bean
  CompletePixPayment autraCompletePixPayment(
      AutraPixPayments pixPayments, AutraCallbacks callbacks, UnitOfWork unitOfWork) {
    return new CompletePixPayment(pixPayments, callbacks, unitOfWork);
  }

  @Bean
  SettlePixPayment autraSettlePixPayment(
      AutraPixPayments pixPayments, AutraCallbacks callbacks, UnitOfWork unitOfWork) {
    return new SettlePixPayment(pixPayments, callbacks, unitOfWork);
  }
}
