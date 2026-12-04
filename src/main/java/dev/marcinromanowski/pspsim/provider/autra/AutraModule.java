package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.credentials.ProviderAccounts;
import dev.marcinromanowski.pspsim.kernel.fault.DelayedDeliveries;
import dev.marcinromanowski.pspsim.kernel.fault.FaultDelayCeiling;
import dev.marcinromanowski.pspsim.kernel.fixture.PaymentMethodFixtures;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioRules;
import dev.marcinromanowski.pspsim.kernel.settings.ProviderSettings;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLogs;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRuns;
import dev.marcinromanowski.pspsim.kernel.transaction.ClaimConstraints;
import dev.marcinromanowski.pspsim.kernel.webhook.AcknowledgementPolicy;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingAccounts;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.AutraPixCheckout;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutAccounts;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutCallbackConfiguration;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutSessions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class AutraModule {

  @Bean
  PixBankingAccounts autraPixBankingAccounts(AutraMerchants merchants) {
    return new AutraPixBankingAccounts(merchants);
  }

  @Bean
  AutraMerchants autraMerchants(JdbcClient jdbc) {
    return new JdbcAutraMerchants(jdbc);
  }

  @Bean
  AutraWebhookSecrets autraWebhookSecrets(JdbcClient jdbc) {
    return new JdbcAutraWebhookSecrets(jdbc);
  }

  @Bean
  AutraWebhookSigning autraWebhookSigning(
      AutraMerchants merchants, AutraWebhookSecrets secrets, IdGenerator ids) {
    return new AutraWebhookSigning(merchants, secrets, ids);
  }

  @Bean
  ClaimConstraints autraMerchantClaims() {
    return JdbcAutraMerchants.CLAIMS;
  }

  @Bean
  AutraSessions autraSessions(JdbcClient jdbc) {
    return new JdbcAutraSessions(jdbc);
  }

  @Bean
  AutraPayments autraPayments(
      JdbcClient jdbc, PlatformTransactionManager transactionManager, KeyedExchangeLogs exchanges) {
    return new JdbcAutraPayments(
        jdbc, new TransactionTemplate(transactionManager), exchanges.sequenced());
  }

  @Bean
  KeyedExchangeLog autraKeyedExchangeLog(KeyedExchangeLogs exchanges) {
    return exchanges.of(AutraKeyMechanisms.MECHANISMS, JdbcAutraKeyedExchanges.EXCHANGES);
  }

  @Bean
  AutraKeyedExchanges autraKeyedExchanges(
      JdbcClient jdbc, @Qualifier("autraKeyedExchangeLog") KeyedExchangeLog log) {
    return new JdbcAutraKeyedExchanges(jdbc, log);
  }

  @Bean
  AutraCardSessions autraCardSessions(JdbcClient jdbc) {
    return new JdbcAutraCardSessions(jdbc);
  }

  @Bean
  AutraPayerCards autraPayerCards(PaymentMethodFixtures fixtures) {
    return new AutraPayerCards(fixtures);
  }

  @Bean
  OpenCardSession autraOpenCardSession(
      AutraCardSessions cardSessions,
      IdGenerator ids,
      ScenarioEngine scenarios,
      @Value("${simulator.public-base-url}") String publicBaseUrl) {
    return new OpenCardSession(cardSessions, ids, scenarios, publicBaseUrl);
  }

  @Bean
  TokenizeOnTheHostedPage autraTokenizeOnTheHostedPage(
      AutraCardSessions cardSessions, AutraPayerCards cards, IdGenerator ids) {
    return new TokenizeOnTheHostedPage(cardSessions, cards, ids);
  }

  @Bean
  PayerOnTheHostedCardPage autraPayerOnTheHostedCardPage(
      AutraCardSessions cardSessions,
      @Qualifier("autraProvider") SimulatorProvider autraProvider,
      AuditTrail audit,
      SimulatorClock clock,
      IdGenerator ids) {
    return new PayerOnTheHostedCardPage(cardSessions, autraProvider, audit, clock, ids);
  }

  @Bean
  AutraStoredCards autraStoredCards(
      AutraCardSessions cardSessions, PaymentMethodFixtures fixtures) {
    return new AutraStoredCards(cardSessions, fixtures);
  }

  @Bean
  ChargeStoredCard autraChargeStoredCard(
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      AutraSessions sessions,
      AutraStoredCards storedCards,
      IdGenerator ids,
      ScenarioEngine scenarios) {
    return new ChargeStoredCard(payments, exchanges, sessions, storedCards, ids, scenarios);
  }

  @Bean
  ProviderSettings autraSettings() {
    return AutraSettings.DECLARED;
  }

  @Bean
  AcknowledgementPolicy autraCallbackAcknowledgement() {
    return new AutraCallbackAcknowledgement();
  }

  @Bean
  PixCheckoutAccounts autraPixCheckoutAccounts(AutraMerchants merchants) {
    return new AutraPixCheckoutAccounts(merchants);
  }

  @Bean
  PixCheckoutSessions autraPixCheckoutSessions(AutraSessions sessions, OpenAcquiringSession open) {
    return new AutraPixCheckoutSessions(sessions, open);
  }

  @Bean
  PixCheckoutCallbackConfiguration autraPixCheckoutCallbackConfiguration(
      ProviderAccounts accounts) {
    return new AutraPixCheckoutCallbackSettings(accounts);
  }

  @Bean
  IssueAccessToken autraIssueAccessToken(AutraSessions sessions, IdGenerator ids) {
    return new IssueAccessToken(sessions, ids);
  }

  @Bean
  OpenAcquiringSession autraOpenAcquiringSession(
      AutraSessions sessions, IdGenerator ids, ScenarioEngine scenarios) {
    return new OpenAcquiringSession(sessions, ids, scenarios);
  }

  @Bean
  PreAuthorize autraPreAuthorize(
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      AutraSessions sessions,
      AutraStoredCards storedCards,
      IdGenerator ids,
      ScenarioEngine scenarios) {
    return new PreAuthorize(payments, exchanges, sessions, storedCards, ids, scenarios);
  }

  @Bean
  CaptureHold autraCaptureHold(
      AutraPayments payments, AutraKeyedExchanges exchanges, ScenarioEngine scenarios) {
    return new CaptureHold(payments, exchanges, scenarios);
  }

  @Bean
  ReverseOrRelease autraReverseOrRelease(
      AutraPayments payments, AutraKeyedExchanges exchanges, ScenarioEngine scenarios) {
    return new ReverseOrRelease(payments, exchanges, scenarios);
  }

  @Bean
  LookUpPayment autraLookUpPayment(AutraPayments payments) {
    return new LookUpPayment(payments);
  }

  @Bean
  ListPayments autraListPayments(AutraPayments payments) {
    return new ListPayments(payments);
  }

  @Bean
  AutraApiExecution autraApiExecution(
      AutraMerchants merchants,
      AutraSessions sessions,
      TestRuns testRuns,
      AuditTrail audit,
      SimulatorClock clock,
      IdGenerator ids,
      IssueAccessToken issueAccessToken,
      @Value("${simulator.default-test-run-id}") String defaultTestRunId) {
    return new AutraApiExecution(
        merchants,
        sessions,
        testRuns,
        audit,
        clock,
        ids,
        TestRunId.of(defaultTestRunId),
        issueAccessToken);
  }

  @Bean
  AutraHttpResponses autraHttpResponses(
      DelayedDeliveries delays, FaultDelayCeiling faultDelayCeiling) {
    return new AutraHttpResponses(delays, faultDelayCeiling);
  }

  @Bean
  AutraApi autraApi(
      AutraApiExecution execution,
      OpenAcquiringSession openAcquiringSession,
      OpenCardSession openCardSession,
      ChargeStoredCard chargeStoredCard,
      PreAuthorize preAuthorize,
      CaptureHold captureHold,
      ReverseOrRelease reverseOrRelease,
      AutraPixCheckout pixCheckout,
      LookUpPayment lookUpPayment,
      ListPayments listPayments) {
    return new AutraApi(
        execution,
        openAcquiringSession,
        openCardSession,
        chargeStoredCard,
        preAuthorize,
        captureHold,
        reverseOrRelease,
        pixCheckout,
        lookUpPayment,
        listPayments);
  }

  @Bean
  SimulatorProvider autraProvider(
      AutraMerchants merchants,
      AutraSessions sessions,
      AutraPayments payments,
      AutraKeyedExchanges exchanges,
      AutraPixBanking pixBanking,
      AutraWebhookSigning webhookSigning,
      AutraPixCheckout pixCheckout,
      AutraCardSessions cardSessions,
      AuditTrail audit,
      PaymentMethodFixtures fixtures,
      ScenarioRules scenarios,
      DelayedDeliveries heldResponses,
      SimulatorClock clock,
      OpenAcquiringSession openAcquiringSession,
      OpenCardSession openCardSession,
      ChargeStoredCard chargeStoredCard,
      TokenizeOnTheHostedPage tokenizeOnTheHostedPage,
      PreAuthorize preAuthorize,
      CaptureHold captureHold,
      ReverseOrRelease reverseOrRelease,
      LookUpPayment lookUpPayment,
      ListPayments listPayments,
      WebhookDispatcher callbackDeliveries) {
    return new AutraProvider(
        merchants,
        sessions,
        payments,
        exchanges,
        pixBanking,
        webhookSigning,
        pixCheckout,
        cardSessions,
        audit,
        fixtures,
        scenarios,
        heldResponses,
        clock,
        openAcquiringSession,
        openCardSession,
        chargeStoredCard,
        tokenizeOnTheHostedPage,
        preAuthorize,
        captureHold,
        reverseOrRelease,
        lookUpPayment,
        listPayments,
        callbackDeliveries);
  }
}
