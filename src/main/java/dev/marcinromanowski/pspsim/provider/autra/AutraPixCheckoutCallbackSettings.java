package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.credentials.ProviderAccounts;
import dev.marcinromanowski.pspsim.kernel.credentials.WebhookTarget;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutCallbackConfiguration;
import java.util.ArrayList;
import java.util.List;

final class AutraPixCheckoutCallbackSettings implements PixCheckoutCallbackConfiguration {
  private final ProviderAccounts accounts;

  AutraPixCheckoutCallbackSettings(ProviderAccounts accounts) {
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
}
