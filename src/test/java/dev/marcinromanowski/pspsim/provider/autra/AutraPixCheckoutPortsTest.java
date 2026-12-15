package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAuthorizerMessage;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraMerchantNotFound;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutAccounts;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutCallbackConfiguration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AutraPixCheckoutPortsTest {
  private static final TestRunId RUN = TestRunId.of("autra-pix-checkout-ports");
  private static final TestRunId OTHER_RUN = TestRunId.of("autra-pix-checkout-ports-other");
  private static final String ACCOUNT = "merchant-1";
  private static final String DOCUMENT = "25055662000190";

  @Test
  void the_account_port_projects_the_current_acquiring_policy_in_the_requested_run() {
    AutraDoubles.Merchants merchants =
        new AutraDoubles.Merchants()
            .with(
                AutraDoubles.merchant(
                    RUN,
                    ACCOUNT,
                    DOCUMENT,
                    Map.of(
                        AutraMerchantNotFound.SETTING,
                        "FORBIDDEN",
                        AutraAuthorizerMessage.SETTING,
                        "59 - Suspected fraud")))
            .with(AutraDoubles.merchant(OTHER_RUN, ACCOUNT, "11111111111"));
    PixCheckoutAccounts accounts = new AutraPixCheckoutAccounts(merchants);

    assertThat(accounts.find(RUN, ACCOUNT))
        .contains(
            new AutraAcquiringAccount(
                ACCOUNT, DOCUMENT, AutraMerchantNotFound.FORBIDDEN, "59 - Suspected fraud"));
    assertThat(accounts.find(OTHER_RUN, ACCOUNT).orElseThrow().documentId())
        .isEqualTo("11111111111");
    assertThat(accounts.find(RUN, "missing")).isEmpty();
  }

  @Test
  void a_banking_account_is_an_acquiring_account_for_checkout_under_its_document() {
    AutraDoubles.Merchants merchants =
        new AutraDoubles.Merchants()
            .with(
                AutraMerchant.of(
                    "accounts[0].configuration.",
                    RUN,
                    new ConfiguredAccount(
                        ACCOUNT,
                        Map.of(
                            "clientId",
                            "banking-client",
                            "clientSecret",
                            "synthetic-secret",
                            "bankingAccountUuid",
                            AutraBankingIdentity.AN_ACCOUNT_UUID,
                            "tenantId",
                            AutraBankingIdentity.A_TENANT_ID,
                            "documentId",
                            "98765432000110",
                            "ownerId",
                            "owner-0001"))));

    assertThat(new AutraPixCheckoutAccounts(merchants).find(RUN, ACCOUNT))
        .map(AutraAcquiringAccount::documentId)
        .contains("98765432000110");
  }

  @Test
  void callbacks_keep_target_order_and_duplicates_for_the_account() {
    AutraDoubles.Accounts accounts =
        new AutraDoubles.Accounts()
            .callingBack(RUN, ACCOUNT, "https://merchant.example/first")
            .callingBack(RUN, "another-account", "https://merchant.example/another")
            .callingBack(OTHER_RUN, ACCOUNT, "https://merchant.example/other-run")
            .callingBack(RUN, ACCOUNT, "https://merchant.example/second")
            .callingBack(RUN, ACCOUNT, "https://merchant.example/first");
    PixCheckoutCallbackConfiguration configuration = new AutraPixCheckoutCallbackSettings(accounts);

    assertThat(configuration.targetUrls(RUN, ACCOUNT))
        .containsExactly(
            "https://merchant.example/first",
            "https://merchant.example/second",
            "https://merchant.example/first");
    assertThat(configuration.targetUrls(OTHER_RUN, ACCOUNT))
        .containsExactly("https://merchant.example/other-run");
    assertThat(configuration.targetUrls(RUN, "missing")).isEmpty();
  }
}
