package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AutraPixBankingAccountsTest {
  private static final TestRunId RUN = TestRunId.of("banking-accounts-unit");
  private static final String ACCOUNT = "merchant";
  private final AutraMerchants merchants = mock(AutraMerchants.class);
  private final AutraPixBankingAccounts accounts = new AutraPixBankingAccounts(merchants);

  @Test
  void the_banking_port_reads_the_locked_identity_instead_of_an_unlocked_snapshot() {
    AutraMerchant merchant =
        AutraMerchant.of(
            "account.",
            RUN,
            new ConfiguredAccount(
                ACCOUNT,
                Map.of(
                    "clientId",
                    "synthetic-client",
                    "clientSecret",
                    "synthetic-secret",
                    "bankingAccountUuid",
                    AutraBankingIdentity.AN_ACCOUNT_UUID,
                    "tenantId",
                    AutraBankingIdentity.A_TENANT_ID)));
    when(merchants.lock(RUN, List.of(ACCOUNT))).thenReturn(List.of(merchant));

    assertThat(accounts.lock(RUN, ACCOUNT))
        .contains(
            new dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingAccounts.Account(
                AutraBankingIdentity.AN_ACCOUNT_UUID, AutraBankingIdentity.A_TENANT_ID));
    verify(merchants).lock(RUN, List.of(ACCOUNT));
  }

  @Test
  void missing_and_acquiring_only_accounts_provide_no_banking_identity() {
    assertThat(accounts.lock(RUN, ACCOUNT)).isEmpty();
    AutraMerchant acquiring =
        AutraMerchant.of(
            "account.",
            RUN,
            new ConfiguredAccount(
                ACCOUNT,
                Map.of(
                    "clientId",
                    "synthetic-client",
                    "clientSecret",
                    "synthetic-secret",
                    "documentId",
                    "123")));
    when(merchants.lock(RUN, List.of(ACCOUNT))).thenReturn(List.of(acquiring));

    assertThat(accounts.lock(RUN, ACCOUNT)).isEmpty();
  }
}
