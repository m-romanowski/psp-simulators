package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.pix.checkout.PixCheckoutAccounts;
import java.util.Optional;

final class AutraPixCheckoutAccounts implements PixCheckoutAccounts {
  private final AutraMerchants merchants;

  AutraPixCheckoutAccounts(AutraMerchants merchants) {
    this.merchants = merchants;
  }

  @Override
  public Optional<AutraAcquiringAccount> find(TestRunId run, String accountId) {
    return merchants
        .find(run, accountId)
        .filter(merchant -> merchant.documentId() != null)
        .map(AutraMerchant::acquiringAccount);
  }
}
