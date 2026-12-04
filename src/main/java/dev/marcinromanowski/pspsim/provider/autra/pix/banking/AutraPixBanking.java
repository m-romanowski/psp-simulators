package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredKey;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.FailureCodes;
import dev.marcinromanowski.pspsim.kernel.spi.KeyCarriage;
import dev.marcinromanowski.pspsim.kernel.spi.KeyClaim;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PlacedProviderObject;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

public final class AutraPixBanking {
  public static final String PIX_KEYS_PATH = "/v1/banking/accounts/{accountId}/pix-keys";
  public static final String WEBHOOK_PATH = "/v1/banking/webhooks/{domain}";
  public static final String IMMEDIATE_PATH = "/v1/banking/pix/charges/immediate";
  public static final String CHARGE_PATH = "/v1/banking/pix/charges/{id}";
  public static final String PAYER_PATH = "/autra/pix-banking/pay";
  private static final int KEY_ATTEMPTS = 5;

  private final PixCharges charges;
  private final PixChargePage payerPage;
  private final PixChargeScenarios scenarios;
  private final CreatePixCharge createCharge;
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
      UnitOfWork units,
      PixCharges charges,
      KeyedExchangeLog log,
      String publicBaseUrl,
      PixChargePage payerPage,
      ScenarioEngine scenarios) {
    this.charges = charges;
    this.payerPage = payerPage;
    this.scenarios = new PixChargeScenarios(scenarios, log);
    this.createCharge = new CreatePixCharge(charges, keys, log, ids, publicBaseUrl, this.scenarios);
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

  public static DeclaredKey chargeKey() {
    return new DeclaredKey(
        CreatePixCharge.KEY,
        KeyRole.TRUE_IDEMPOTENCY_KEY,
        KeyCarriage.REQUEST_FIELD,
        "The test run, simulator account, accountUuid and POST immediate operation. This simulator replays the original response, and answers 409 IDEMPOTENCY_CONFLICT for different validated data.",
        new KeyClaim.ClaimedBeforeTheOperationRuns(
            "A concurrent request waits for the account transaction, then receives the original answer or a payload conflict."));
  }

  public AutraOperationResult createCharge(AutraApiCall call, AutraCallContext context) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(context.testRunId(), context.accountId())
                .map(account -> createCharge.handle(call, account, context))
                .orElseGet(BankingAnswers::noAccount));
  }

  public AutraOperationResult getCharge(AutraApiCall call, String id, AutraCallContext context) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(context.testRunId(), context.accountId())
                .flatMap(
                    account ->
                        charges.byVendorId(
                            context.testRunId(), context.accountId(), account.accountUuid(), id))
                .map(
                    charge ->
                        scenarios.decide(
                            call,
                            context,
                            charge.address().account(),
                            charge.txId(),
                            charge.amount(),
                            charge.address().encoded(),
                            PixBankingDeclarations.GET,
                            () ->
                                AutraOperationResult.succeeded(
                                    charge.address().encoded(),
                                    AutraBody.of(200, charge.jsonAt(context.now())))))
                .orElseGet(BankingAnswers::noCharge));
  }

  public static DeclaredOrigination origination() {
    return PixBankingDeclarations.ORIGINATION;
  }

  public static List<ProviderOperation> operations() {
    return PixBankingDeclarations.OPERATIONS;
  }

  public static FailureCodes scenarioFailureCodes() {
    return PixBankingDeclarations.CODES;
  }

  public OriginationOutcome originate(OriginationRequest request, Instant now) {
    return units.keepingOnly(
        result -> true,
        () ->
            PixBankingDeclarations.outcomeOf(
                accounts
                    .lock(request.testRunId(), request.accountId())
                    .map(
                        account ->
                            createCharge.handle(
                                PixBankingDeclarations.callOf(request, account),
                                account,
                                new AutraCallContext(
                                    request.testRunId(),
                                    request.accountId(),
                                    now,
                                    request.askedBy())))
                    .orElseGet(BankingAnswers::noAccount)));
  }

  public String missingPayerPage() {
    return payerPage.missing();
  }

  public static Map<String, String> payerHeaders() {
    return PixChargePage.HEADERS;
  }

  public Optional<String> payerPage(TestRunId run, String address, Instant now) {
    return PixChargeAddress.decoded(address)
        .flatMap(decoded -> charges.at(run, decoded))
        .map(charge -> payerPage.rendered(charge, now));
  }

  public static boolean ownsAddress(String value) {
    return value.startsWith(PixChargeAddress.SPACE);
  }

  public Optional<ProviderObjectState> state(TestRunId run, String address, Instant now) {
    return PixChargeAddress.decoded(address)
        .flatMap(decoded -> charges.at(run, decoded))
        .map(charge -> charge.stateAt(now));
  }

  public List<ProviderObjectState> states(TestRunId run, List<String> addresses, Instant now) {
    return charges
        .atAll(
            run,
            addresses.stream().map(PixChargeAddress::decoded).flatMap(Optional::stream).toList())
        .stream()
        .map(charge -> charge.stateAt(now))
        .toList();
  }

  public Optional<ProviderObjectCursor> placeOf(TestRunId run, String address) {
    return PixChargeAddress.decoded(address)
        .flatMap(decoded -> charges.arrival(run, decoded))
        .map(arrival -> new ProviderObjectCursor(arrival, address));
  }

  public List<PlacedProviderObject> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit, Instant now) {
    return charges.newestFirst(run, after, limit).stream()
        .map(
            arrived ->
                new PlacedProviderObject(
                    new ProviderObjectCursor(arrived.arrival(), arrived.row().address().encoded()),
                    arrived.row().stateAt(now)))
        .toList();
  }

  public boolean hasRuntime(TestRunId run, String accountId) {
    return keys.hasKeys(run, accountId)
        || subscriptions.find(run, accountId).isPresent()
        || charges.hasCharges(run, accountId);
  }

  public int clear(TestRunId run) {
    return keys.clear(run) + subscriptions.clear(run) + charges.clear(run);
  }

  public int clearAll() {
    return keys.clearAll() + subscriptions.clearAll() + charges.clearAll();
  }
}
