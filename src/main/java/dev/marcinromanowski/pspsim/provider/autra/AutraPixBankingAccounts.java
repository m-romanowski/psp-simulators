package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingAccounts;
import java.util.List;
import java.util.Optional;

final class AutraPixBankingAccounts implements PixBankingAccounts {
  private final AutraMerchants merchants;

  AutraPixBankingAccounts(AutraMerchants merchants) {
    this.merchants = merchants;
  }

  @Override
  public Optional<Account> lock(TestRunId run, String accountId) {
    return merchants.lock(run, List.of(accountId)).stream()
        .findFirst()
        .flatMap(
            merchant ->
                Optional.ofNullable(merchant.banking())
                    .map(
                        identity ->
                            new Account(
                                identity.accountUuid(),
                                identity.tenantId(),
                                merchant.documentId(),
                                merchant.bankingOwner(),
                                merchant.incubating())));
  }
}
