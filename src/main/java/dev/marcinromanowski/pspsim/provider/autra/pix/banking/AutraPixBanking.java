package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public final class AutraPixBanking {
  public static final String PIX_KEYS_PATH = "/v1/banking/accounts/{accountId}/pix-keys";
  public static final String WEBHOOK_PATH = "/v1/banking/webhooks/{domain}";
  private static final int KEY_ATTEMPTS = 5;

  private final PixBankingAccounts accounts;
  private final PixKeys keys;
  private final PixSubscriptions subscriptions;
  private final PutPixSubscription putSubscription;
  private final IdGenerator ids;
  private final UnitOfWork units;

  AutraPixBanking(
      PixBankingAccounts accounts,
      PixKeys keys,
      PixSubscriptions subscriptions,
      PixBankingSecrets secrets,
      IdGenerator ids,
      UnitOfWork units) {
    this.subscriptions = subscriptions;
    this.putSubscription = new PutPixSubscription(subscriptions, secrets, ids);
    this.accounts = accounts;
    this.keys = keys;
    this.ids = ids;
    this.units = units;
  }

  public static AutraOperationResult unauthenticated() {
    return BankingAnswers.unauthenticated();
  }

  public AutraOperationResult listKeys(String accountUuid, AutraCallContext context) {
    return owned(
        accountUuid,
        context,
        () ->
            AutraOperationResult.succeeded(
                null,
                AutraBody.of(
                    200,
                    AutraJson.object(
                        Map.of(
                            "items",
                            AutraJson.array(
                                keys.of(context.testRunId(), context.accountId()).stream()
                                    .map(PixKey::json)
                                    .toList()))))));
  }

  public AutraOperationResult createKey(
      AutraApiCall call, String accountUuid, AutraCallContext context) {
    return owned(accountUuid, context, () -> create(call, accountUuid, context));
  }

  private AutraOperationResult owned(
      String accountUuid, AutraCallContext context, Supplier<AutraOperationResult> operation) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                    .lock(context.testRunId(), context.accountId())
                    .filter(account -> account.accountUuid().equals(accountUuid))
                    .isEmpty()
                ? BankingAnswers.noAccount()
                : operation.get());
  }

  private AutraOperationResult create(
      AutraApiCall call, String accountUuid, AutraCallContext context) {
    Optional<AutraJson.JsonObject> parsed = call.body();
    if (parsed.isEmpty()) {
      return BankingAnswers.badRequest("A JSON object containing type is required.");
    }
    AutraJson.JsonObject body = parsed.get();
    if (!Set.of("type").containsAll(body.members().keySet())) {
      return BankingAnswers.badRequest("This simulator accepts only the type field.");
    }
    if (body.text("type").filter("EVP"::equals).isEmpty()) {
      return BankingAnswers.unsupportedType();
    }
    for (int attempt = 0; attempt < KEY_ATTEMPTS; attempt++) {
      PixKey key =
          new PixKey(
              AutraIdentifiers.uuidOf(ids),
              accountUuid,
              context.now().truncatedTo(ChronoUnit.MICROS));
      if (keys.insertIfAbsent(context.testRunId(), context.accountId(), key)) {
        return AutraOperationResult.succeeded(null, AutraBody.of(200, key.json()));
      }
    }
    throw new IllegalStateException(
        "No unused EVP key could be generated in " + KEY_ATTEMPTS + " attempts.");
  }

  public AutraOperationResult putSubscription(
      AutraApiCall call, String domain, AutraCallContext context) {
    return units.keepingOnly(
        result -> true,
        () -> {
          Optional<PixBankingAccounts.Account> account =
              accounts.lock(context.testRunId(), context.accountId());
          if (account.isEmpty()) {
            return BankingAnswers.noAccount();
          }
          if (!"pix-payments".equals(domain)) {
            return BankingAnswers.refusedSetup(
                "UNSUPPORTED_DOMAIN", "This simulator supports only the pix-payments domain.");
          }
          return putSubscription.handle(call, account.get(), context);
        });
  }

  public boolean hasRuntime(TestRunId run, String accountId) {
    return keys.hasKeys(run, accountId) || subscriptions.find(run, accountId).isPresent();
  }

  public int clear(TestRunId run) {
    return keys.clear(run) + subscriptions.clear(run);
  }

  public int clearAll() {
    return keys.clearAll() + subscriptions.clearAll();
  }
}
