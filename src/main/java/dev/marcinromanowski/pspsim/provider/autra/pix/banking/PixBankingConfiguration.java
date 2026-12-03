package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class PixBankingConfiguration {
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
      UnitOfWork units) {
    return new AutraPixBanking(accounts, keys, subscriptions, secrets, ids, units);
  }
}
