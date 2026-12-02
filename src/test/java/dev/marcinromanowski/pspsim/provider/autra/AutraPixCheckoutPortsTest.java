package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAuthorizerMessage;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraMerchantNotFound;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutAccounts;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutCallbackConfiguration;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AutraPixCheckoutPortsTest {
  private static final TestRunId RUN = TestRunId.of("autra-pix-checkout-ports");
  private static final TestRunId OTHER_RUN = TestRunId.of("autra-pix-checkout-ports-other");
  private static final String ACCOUNT = "merchant-1";
  private static final String DOCUMENT = "25055662000190";
  private static final String SECRET = "a-synthetic-secret-at-least-thirty-two-characters";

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
  void callbacks_keep_target_order_and_duplicates_for_the_account_and_read_its_current_secret() {
    AutraDoubles.Merchants merchants = new AutraDoubles.Merchants();
    AutraDoubles.Accounts accounts =
        new AutraDoubles.Accounts()
            .callingBack(RUN, ACCOUNT, "https://merchant.example/first")
            .callingBack(RUN, "another-account", "https://merchant.example/another")
            .callingBack(OTHER_RUN, ACCOUNT, "https://merchant.example/other-run")
            .callingBack(RUN, ACCOUNT, "https://merchant.example/second")
            .callingBack(RUN, ACCOUNT, "https://merchant.example/first");
    PixCheckoutCallbackConfiguration configuration =
        new AutraPixCheckoutCallbackSettings(merchants, accounts);

    assertThat(configuration.targetUrls(RUN, ACCOUNT))
        .containsExactly(
            "https://merchant.example/first",
            "https://merchant.example/second",
            "https://merchant.example/first");
    assertThat(configuration.targetUrls(OTHER_RUN, ACCOUNT))
        .containsExactly("https://merchant.example/other-run");
    assertThat(configuration.targetUrls(RUN, "missing")).isEmpty();
    assertThat(configuration.signingSecret(RUN, ACCOUNT)).isNull();

    merchants.merge(
        RUN,
        List.of(
            AutraDoubles.merchant(
                RUN, ACCOUNT, DOCUMENT, Map.of(AutraWebhookSecret.SETTING, SECRET))));
    assertThat(configuration.signingSecret(RUN, ACCOUNT)).isEqualTo(SECRET);
    assertThat(configuration.signingSecret(OTHER_RUN, ACCOUNT)).isNull();
    merchants.merge(RUN, List.of(AutraDoubles.merchant(RUN, ACCOUNT, DOCUMENT)));
    assertThat(configuration.signingSecret(RUN, ACCOUNT)).isNull();
  }
}
