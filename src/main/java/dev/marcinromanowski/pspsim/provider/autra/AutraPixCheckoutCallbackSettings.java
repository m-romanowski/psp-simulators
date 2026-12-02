package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.credentials.ProviderAccounts;
import dev.marcinromanowski.pspsim.kernel.credentials.WebhookTarget;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutCallbackConfiguration;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class AutraPixCheckoutCallbackSettings implements PixCheckoutCallbackConfiguration {
  private final AutraMerchants merchants;
  private final ProviderAccounts accounts;

  AutraPixCheckoutCallbackSettings(AutraMerchants merchants, ProviderAccounts accounts) {
    this.merchants = merchants;
    this.accounts = accounts;
  }

  @Override
  public List<String> targetUrls(TestRunId run, String accountId) {
    List<String> urls = new ArrayList<>();
    for (WebhookTarget target : accounts.webhookTargetsOf(AutraIdentity.AUTRA, run)) {
      if (target.accountId().equals(accountId)) {
        urls.add(target.url());
      }
    }
    return List.copyOf(urls);
  }

  @Override
  public @Nullable String signingSecret(TestRunId run, String accountId) {
    return merchants.find(run, accountId).map(AutraMerchant::webhookSecret).orElse(null);
  }
}
