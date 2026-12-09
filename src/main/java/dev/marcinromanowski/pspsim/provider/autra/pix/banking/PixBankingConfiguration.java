package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.thymeleaf.spring6.SpringTemplateEngine;

@Configuration(proxyBeanMethods = false)
class PixBankingConfiguration {
  @Bean
  PixReceipts autraBankingPixReceipts(JdbcClient jdbc) {
    return new JdbcPixReceipts(jdbc);
  }

  @Bean
  PixCharges autraBankingPixCharges(JdbcClient jdbc) {
    return new JdbcPixCharges(jdbc);
  }

  @Bean
  PixReversals autraBankingPixReversals(JdbcClient jdbc) {
    return new JdbcPixReversals(jdbc);
  }

  @Bean
  PixKeys autraBankingPixKeys(JdbcClient jdbc) {
    return new JdbcPixKeys(jdbc);
  }

  @Bean
  PixSubscriptions autraBankingPixSubscriptions(JdbcClient jdbc) {
    return new JdbcPixSubscriptions(jdbc);
  }

  @Bean
  AutraPixBanking autraPixBanking(
      PixBankingAccounts accounts,
      PixKeys keys,
      PixSubscriptions subscriptions,
      PixBankingSecrets secrets,
      IdGenerator ids,
      UnitOfWork units,
      PixCharges charges,
      @Qualifier("autraKeyedExchangeLog") KeyedExchangeLog log,
      @Value("${simulator.public-base-url}") String publicBaseUrl,
      SpringTemplateEngine templates,
      ApplicationContext application,
      ScenarioEngine scenarios,
      PixReceipts receipts,
      WebhookDispatcher dispatcher,
      PixReversals reversals) {
    return new AutraPixBanking(
        accounts,
        keys,
        subscriptions,
        secrets,
        ids,
        units,
        charges,
        log,
        publicBaseUrl,
        new PixChargePage(templates, application),
        scenarios,
        receipts,
        dispatcher,
        reversals);
  }
}
