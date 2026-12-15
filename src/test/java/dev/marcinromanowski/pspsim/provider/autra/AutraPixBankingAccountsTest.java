package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
                    AutraBankingIdentity.A_TENANT_ID,
                    "documentId",
                    "12345678000190",
                    "ownerId",
                    "owner-0001")));
    when(merchants.lock(RUN, List.of(ACCOUNT))).thenReturn(List.of(merchant));

    assertThat(accounts.lock(RUN, ACCOUNT))
        .contains(
            new dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingAccounts.Account(
                AutraBankingIdentity.AN_ACCOUNT_UUID,
                AutraBankingIdentity.A_TENANT_ID,
                "12345678000190",
                "owner-0001",
                Set.of()));
    verify(merchants).lock(RUN, List.of(ACCOUNT));
  }

  @Test
  void the_banking_port_reads_the_document_the_owner_and_the_incubated_features_of_the_account() {
    Map<String, String> declared = new java.util.LinkedHashMap<>();
    declared.put("clientId", "synthetic-client");
    declared.put("clientSecret", "synthetic-secret");
    declared.put("documentId", "12345678000190");
    declared.put("bankingAccountUuid", AutraBankingIdentity.AN_ACCOUNT_UUID);
    declared.put("tenantId", AutraBankingIdentity.A_TENANT_ID);
    declared.put("ownerId", "owner-1");
    declared.put("incubating", "reversal-correlation");
    AutraMerchant merchant =
        AutraMerchant.of("account.", RUN, new ConfiguredAccount(ACCOUNT, declared));
    when(merchants.lock(RUN, List.of(ACCOUNT))).thenReturn(List.of(merchant));

    assertThat(accounts.lock(RUN, ACCOUNT))
        .contains(
            new dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingAccounts.Account(
                AutraBankingIdentity.AN_ACCOUNT_UUID,
                AutraBankingIdentity.A_TENANT_ID,
                "12345678000190",
                "owner-1",
                Set.of(
                    dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature
                        .REVERSAL_CORRELATION)));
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
