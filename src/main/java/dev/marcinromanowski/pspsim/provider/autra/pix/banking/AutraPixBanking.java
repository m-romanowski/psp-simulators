package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.AccountBalance;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredKey;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.FailureCodes;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOffer;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.HostedPageContract;
import dev.marcinromanowski.pspsim.kernel.spi.KeyCarriage;
import dev.marcinromanowski.pspsim.kernel.spi.KeyClaim;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.PlacedProviderObject;
import dev.marcinromanowski.pspsim.kernel.spi.ProcessingStates;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectState;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderOperation;
import dev.marcinromanowski.pspsim.kernel.spi.ScheduledWebhook;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepRequest;
import dev.marcinromanowski.pspsim.kernel.spi.UnknownProviderObjectException;
import dev.marcinromanowski.pspsim.kernel.spi.WebhookScheduleRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.WhereAPayerPageIsRecorded;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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
  public static final String REVERSALS_PATH = "/v1/banking/pix/reversals";
  public static final String REVERSAL_PATH = "/v1/banking/pix/reversals/{id}";
  public static final String PAYER_PATH = "/autra/pix-banking/pay";
  private static final int KEY_ATTEMPTS = 5;
  private static final KeyClaim CHARGE_TRANSACTION_CLAIM =
      new KeyClaim.ClaimedBeforeTheOperationRuns(
          "A concurrent request waits for the account transaction, then receives the original charge answer or a payload conflict.");
  private static final KeyClaim REVERSAL_TRANSACTION_CLAIM =
      new KeyClaim.ClaimedBeforeTheOperationRuns(
          "A concurrent request waits for the account transaction, then receives the reversal the key holds.");

  private final PixReceipts receipts;
  private final PixBankingBalances balances;
  private final ReceivePixCharge receive;
  private final PixCharges charges;
  private final PixChargePage payerPage;
  private final PixBankingScenarios scenarios;
  private final CreatePixCharge createCharge;
  private final PixReversals reversals;
  private final CreatePixReversal createReversal;
  private final PixReversalWebhooks reversalWebhooks;
  private final PixBankingAccounts accounts;
  private final PixKeys keys;
  private final PixSubscriptions subscriptions;
  private final PutPixSubscription putSubscription;
  private final PixBankingSecrets secrets;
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
      ScenarioEngine scenarios,
      PixReceipts receipts,
      WebhookDispatcher dispatcher,
      PixReversals reversals) {
    this.receipts = receipts;
    PixWebhookQueue queue = new PixWebhookQueue(subscriptions, dispatcher);
    this.receive = new ReceivePixCharge(receipts, queue, ids);
    this.charges = charges;
    this.payerPage = payerPage;
    this.scenarios = new PixBankingScenarios(scenarios, log);
    this.createCharge = new CreatePixCharge(charges, keys, log, ids, publicBaseUrl, this.scenarios);
    this.reversals = reversals;
    this.reversalWebhooks = new PixReversalWebhooks(reversals, queue);
    this.balances = new PixBankingBalances(receipts, reversals);
    this.createReversal =
        new CreatePixReversal(
            reversals, charges, receipts, balances, log, ids, reversalWebhooks, this.scenarios);
    this.subscriptions = subscriptions;
    this.putSubscription = new PutPixSubscription(subscriptions, secrets, ids);
    this.secrets = secrets;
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
    return owned(accountUuid, context, () -> create(call.body(), accountUuid, context));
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
      Optional<AutraJson.JsonObject> parsed, String accountUuid, AutraCallContext context) {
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

  public static List<DeclaredKey> keys() {
    return List.of(chargeIdempotencyKey(), reversalIdempotencyKey(), reversalIdempotencyHeader());
  }

  static DeclaredKey chargeIdempotencyKey() {
    return new DeclaredKey(
        CreatePixCharge.KEY,
        KeyRole.TRUE_IDEMPOTENCY_KEY,
        KeyCarriage.REQUEST_FIELD,
        "The test run, simulator account, accountUuid and operation. A repeat with the same validated data replays the original response, and a repeat with different validated data answers 409 IDEMPOTENCY_CONFLICT.",
        CHARGE_TRANSACTION_CLAIM,
        List.of(CreatePixCharge.OPERATION));
  }

  static DeclaredKey reversalIdempotencyKey() {
    return new DeclaredKey(
        PixReversalRequest.KEY_FIELD,
        KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
        KeyCarriage.REQUEST_FIELD,
        "The test run and the Autra tenant of the Banking account. A request under a key a reversal holds answers 200 with that reversal in its current state whatever the rest of its validated data says, executing nothing again.",
        REVERSAL_TRANSACTION_CLAIM,
        List.of(CreatePixReversal.OPERATION));
  }

  static DeclaredKey reversalIdempotencyHeader() {
    return new DeclaredKey(
        PixReversalRequest.HEADER,
        KeyRole.CURRENT_STATE_IDEMPOTENCY_KEY,
        KeyCarriage.HEADER,
        "Scoped like the idempotencyKey field of a reversal: the test run and the Autra tenant of the Banking account. When the header and the idempotencyKey field are both sent they must be equal. Every keyed request is recorded under the idempotencyKey field, whichever way the key was sent. A request under a key a reversal holds answers 200 with that reversal in its current state whatever the rest of its validated data says, executing nothing again.",
        REVERSAL_TRANSACTION_CLAIM,
        List.of(CreatePixReversal.OPERATION));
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

  public AutraOperationResult createReversal(AutraApiCall call, AutraCallContext context) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(context.testRunId(), context.accountId())
                .map(account -> createReversal.handle(call, account, context))
                .orElseGet(BankingAnswers::noAccount));
  }

  public AutraOperationResult getReversal(AutraApiCall call, String id, AutraCallContext context) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(context.testRunId(), context.accountId())
                .filter(
                    account ->
                        !call.namesTheQueryParameter("accountUuid")
                            || call.queryParameter("accountUuid")
                                .filter(account.accountUuid()::equals)
                                .isPresent())
                .flatMap(
                    account ->
                        reversals.byId(
                            context.testRunId(), context.accountId(), account.accountUuid(), id))
                .map(
                    reversal ->
                        AutraOperationResult.succeeded(
                            reversal.address().encoded(),
                            AutraBody.of(200, reversal.jsonAt(context.now()))))
                .orElseGet(BankingAnswers::noReversal));
  }

  public AutraOperationResult listReversals(AutraApiCall call, AutraCallContext context) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(context.testRunId(), context.accountId())
                .map(account -> ReadPixReversals.listed(call, account, reversals, context))
                .orElseGet(BankingAnswers::noAccount));
  }

  public static DeclaredOrigination origination() {
    return PixBankingDeclarations.ORIGINATION;
  }

  public static DeclaredOrigination reversalOrigination() {
    return PixBankingDeclarations.REVERSAL_ORIGINATION;
  }

  public static boolean originates(String startedAs) {
    return PixBankingDeclarations.originates(startedAs);
  }

  public static boolean suggestsThePaymentsReceivedFor(String fieldKey) {
    return PixReversalRequest.END_TO_END.equals(fieldKey);
  }

  public List<AValueAFieldOffers> thePaymentsReceived(TestRunId run, String accountId) {
    return PixBankingDeclarations.thePaymentsReceived(charges.paidTo(run, accountId));
  }

  public static boolean suggestsTheActiveKeysFor(String fieldKey) {
    return PixBankingDeclarations.PIX_KEY.equals(fieldKey);
  }

  public List<AValueAFieldOffers> theActiveKeys(TestRunId run, String accountId) {
    return PixBankingSetup.theActiveKeys(keys.of(run, accountId));
  }

  public AccountSetup setup(TestRunId run, String accountId) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(run, accountId)
                .map(account -> setupOf(run, accountId, account))
                .orElseGet(() -> PixBankingSetup.notConfigured(accountId)));
  }

  public SetupStepOutcome performSetupStep(SetupStepRequest request, Instant now) {
    if (!PixBankingSetupSteps.isOneOfItsSteps(request.step())) {
      return new SetupStepOutcome.NoSuchStep(PixBankingSetupSteps.NO_SUCH_STEP);
    }
    if (PixBankingSetup.WEBHOOK.equals(request.step())
        && request.fields().containsKey(PixBankingSetupSteps.SECRET)) {
      return new SetupStepOutcome.RefusedByTheProvider(PixBankingSetupSteps.NEVER_A_SECRET);
    }
    return units.keepingOnly(
        SetupStepOutcome.Performed.class::isInstance,
        () ->
            accounts
                .lock(request.testRunId(), request.accountId())
                .map(
                    account ->
                        performed(
                            request,
                            account,
                            new AutraCallContext(
                                request.testRunId(), request.accountId(), now, request.askedBy())))
                .orElseGet(
                    () ->
                        new SetupStepOutcome.RefusedByTheProvider(PixBankingSetup.NOT_CONFIGURED)));
  }

  private SetupStepOutcome performed(
      SetupStepRequest request, PixBankingAccounts.Account account, AutraCallContext context) {
    Optional<String> refusal =
        PixBankingSetup.KEY.equals(request.step())
            ? refusalOf(
                create(
                    Optional.of(PixBankingSetupSteps.theKeyRequest(request.fields())),
                    account.accountUuid(),
                    context))
            : putSubscription.keepingTheActiveSecret(
                PixBankingSetupSteps.theSubscriptionRequest(request.fields()), account, context);
    return refusal
        .<SetupStepOutcome>map(SetupStepOutcome.RefusedByTheProvider::new)
        .orElseGet(SetupStepOutcome.Performed::new);
  }

  private static Optional<String> refusalOf(AutraOperationResult result) {
    return result.outcome() == ProviderOutcome.SUCCESS
        ? Optional.empty()
        : Optional.of(BankingAnswers.inItsOwnWords(result));
  }

  private AccountSetup setupOf(
      TestRunId run, String accountId, PixBankingAccounts.Account account) {
    return PixBankingSetup.of(
        accountId,
        account,
        keys.of(run, accountId),
        subscriptions.find(run, accountId).orElse(null),
        secrets.theActiveSecret(run, accountId));
  }

  public static List<ProviderOperation> operations() {
    return PixBankingDeclarations.OPERATIONS;
  }

  public static FailureCodes scenarioFailureCodes(String operation, List<String> acquiring) {
    return PixBankingDeclarations.codesOf(operation, acquiring);
  }

  public static ProcessingStates processingStates() {
    return PixBankingDeclarations.PROCESSING;
  }

  public OriginationOutcome originate(OriginationRequest request, Instant now) {
    DeclaredOrigination way = PixBankingDeclarations.wayOf(request);
    return units.keepingOnly(
        result -> true,
        () ->
            PixBankingDeclarations.outcomeOf(
                accounts
                    .lock(request.testRunId(), request.accountId())
                    .map(account -> started(way, request, account, now))
                    .orElseGet(BankingAnswers::noAccount),
                way));
  }

  private AutraOperationResult started(
      DeclaredOrigination way,
      OriginationRequest request,
      PixBankingAccounts.Account account,
      Instant now) {
    AutraCallContext context =
        new AutraCallContext(request.testRunId(), request.accountId(), now, request.askedBy());
    if (PixBankingDeclarations.REVERSAL_ORIGINATION.equals(way)) {
      return createReversal.handle(
          PixBankingDeclarations.reversalCallOf(request, account), account, context);
    }
    return createCharge.handle(PixBankingDeclarations.callOf(request, account), account, context);
  }

  public static HostedPageContract.AnObjectItKeepsWaiting payerObject() {
    return new HostedPageContract.AnObjectItKeepsWaiting("a Pix Banking charge", false);
  }

  public HostedCompletionOffer hostedCompletion(TestRunId run, String address, Instant now) {
    return PixChargeAddress.decoded(address)
        .flatMap(decoded -> charges.at(run, decoded))
        .map(charge -> ReceivePixCharge.offer(charge, now))
        .orElseGet(
            () ->
                new HostedCompletionOffer.NotOffered(
                    ReceivePixCharge.PROVIDER,
                    "This run holds no Pix Banking charge under that control address."));
  }

  public HostedCompletionOutcome complete(HostedCompletionRequest request, Instant now) {
    return units.keepingOnly(
        HostedCompletionOutcome.Completed.class::isInstance,
        () ->
            PixChargeAddress.decoded(request.providerObjectId())
                .flatMap(
                    address ->
                        accounts
                            .lock(request.testRunId(), address.owner())
                            .filter(account -> account.accountUuid().equals(address.account()))
                            .flatMap(
                                account ->
                                    charges
                                        .at(request.testRunId(), address)
                                        .map(
                                            charge ->
                                                receive.complete(request, charge, account, now))))
                .orElseGet(HostedCompletionOutcome.NoSuchObject::new));
  }

  public AutraOperationResult pay(AutraApiCall call, TestRunId run, String value, Instant now) {
    return units.keepingOnly(
        result -> true,
        () ->
            PixChargeAddress.decoded(value)
                .flatMap(
                    address ->
                        accounts
                            .lock(run, address.owner())
                            .filter(account -> account.accountUuid().equals(address.account()))
                            .flatMap(
                                account ->
                                    charges
                                        .at(run, address)
                                        .map(
                                            charge -> {
                                              if (charge.receipt() == null
                                                  && !charge.payableAt(now)) {
                                                return BankingAnswers.refused(
                                                    409,
                                                    "CHARGE_EXPIRED",
                                                    ReceivePixCharge.EXPIRED,
                                                    RefusalSubject.theObject(value));
                                              }
                                              var context =
                                                  new AutraCallContext(
                                                      run,
                                                      address.owner(),
                                                      now,
                                                      ObjectOrigin.PROVIDER_API);
                                              return scenarios.decide(
                                                  call,
                                                  context,
                                                  address.account(),
                                                  charge.txId(),
                                                  charge.amount(),
                                                  value,
                                                  PixBankingDeclarations.PAY,
                                                  () -> {
                                                    receive.complete(
                                                        new HostedCompletionRequest(
                                                            run,
                                                            value,
                                                            PayerOutcome.PAID,
                                                            null,
                                                            ObjectOrigin.PROVIDER_API),
                                                        charge,
                                                        account,
                                                        now);
                                                    return AutraOperationResult.succeeded(
                                                        value,
                                                        AutraBody.of(
                                                            200,
                                                            charges
                                                                .at(run, address)
                                                                .orElseThrow()
                                                                .jsonAt(now)));
                                                  });
                                            })))
                .orElseGet(BankingAnswers::noCharge));
  }

  public List<ScheduledWebhook> schedule(WebhookScheduleRequest request, Instant now) {
    return units.keepingOnly(
        result -> true,
        () -> {
          Optional<PixChargeAddress> charge = PixChargeAddress.decoded(request.providerObjectId());
          if (charge.isPresent()) {
            return lockedFor(request.testRunId(), charge.get().owner(), charge.get().account())
                .flatMap(
                    account ->
                        charges
                            .at(request.testRunId(), charge.get())
                            .map(found -> receive.schedule(request, found, account)))
                .orElseThrow(
                    () ->
                        new UnknownProviderObjectException(
                            "This run holds no Pix Banking charge under that control address."));
          }
          return PixReversalAddress.decoded(request.providerObjectId())
              .flatMap(
                  address ->
                      lockedFor(request.testRunId(), address.owner(), address.account())
                          .flatMap(
                              account ->
                                  reversals
                                      .at(request.testRunId(), address)
                                      .map(
                                          reversal ->
                                              reversalWebhooks.schedule(
                                                  request, reversal, account, now))))
              .orElseThrow(
                  () ->
                      new UnknownProviderObjectException(
                          "This run holds no Pix Banking charge or reversal under that control address."));
        });
  }

  private Optional<PixBankingAccounts.Account> lockedFor(
      TestRunId run, String owner, String account) {
    return accounts.lock(run, owner).filter(locked -> locked.accountUuid().equals(account));
  }

  public Optional<AccountBalance> balance(TestRunId run, String accountId, Instant now) {
    return units.keepingOnly(
        result -> true,
        () ->
            accounts
                .lock(run, accountId)
                .map(
                    account ->
                        new AccountBalance(
                            accountId,
                            account.accountUuid(),
                            "BRL",
                            balances.at(run, accountId, account.accountUuid(), now))));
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

  public WhereAPayerPageIsRecorded whereItsPayerIsRecorded(
      @Nullable String theRunItNamed, String address) {
    TestRunId run = TestRunId.theRunARowAboutThisRequestBelongsTo(theRunItNamed, TestRunId.UNKNOWN);
    if (TestRunId.UNKNOWN.equals(run)) {
      return WhereAPayerPageIsRecorded.underTheRunItNamed(theRunItNamed);
    }
    return PixChargeAddress.decoded(address)
            .flatMap(decoded -> charges.at(run, decoded))
            .isPresent()
        ? WhereAPayerPageIsRecorded.underItsObject(run)
        : WhereAPayerPageIsRecorded.underTheRunItNamed(theRunItNamed);
  }

  public String ownerOf(String value) {
    return PixChargeAddress.decoded(value).map(PixChargeAddress::owner).orElse("");
  }

  public static String reversalAddress(String accountId, String bankingAccount, String reversal) {
    return new PixReversalAddress(accountId, bankingAccount, reversal).encoded();
  }

  public static boolean ownsAddress(String value) {
    return value.startsWith(PixBankingAddresses.SPACE);
  }

  public Optional<ProviderObjectState> state(TestRunId run, String address, Instant now) {
    return PixChargeAddress.decoded(address)
        .flatMap(decoded -> charges.at(run, decoded))
        .map(charge -> charge.stateAt(now))
        .or(
            () ->
                PixReversalAddress.decoded(address)
                    .flatMap(decoded -> reversals.at(run, decoded))
                    .map(reversal -> reversal.stateAt(now)));
  }

  public List<ProviderObjectState> states(TestRunId run, List<String> addresses, Instant now) {
    List<ProviderObjectState> held = new ArrayList<>();
    charges
        .atAll(
            run,
            addresses.stream().map(PixChargeAddress::decoded).flatMap(Optional::stream).toList())
        .forEach(charge -> held.add(charge.stateAt(now)));
    reversals
        .atAll(
            run,
            addresses.stream().map(PixReversalAddress::decoded).flatMap(Optional::stream).toList())
        .forEach(reversal -> held.add(reversal.stateAt(now)));
    return List.copyOf(held);
  }

  public Optional<ProviderObjectCursor> placeOf(TestRunId run, String address) {
    return PixChargeAddress.decoded(address)
        .flatMap(decoded -> charges.arrival(run, decoded))
        .or(
            () ->
                PixReversalAddress.decoded(address)
                    .flatMap(decoded -> reversals.arrival(run, decoded)))
        .map(arrival -> new ProviderObjectCursor(arrival, address));
  }

  public List<PlacedProviderObject> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit, Instant now) {
    List<PlacedProviderObject> placed = new ArrayList<>();
    charges
        .newestFirst(run, after, limit)
        .forEach(
            arrived ->
                placed.add(
                    new PlacedProviderObject(
                        new ProviderObjectCursor(
                            arrived.arrival(), arrived.row().address().encoded()),
                        arrived.row().stateAt(now))));
    reversals
        .newestFirst(run, after, limit)
        .forEach(
            arrived ->
                placed.add(
                    new PlacedProviderObject(
                        new ProviderObjectCursor(
                            arrived.arrival(), arrived.row().address().encoded()),
                        arrived.row().stateAt(now))));
    return List.copyOf(placed);
  }

  public boolean hasRuntime(TestRunId run, String accountId) {
    return keys.hasKeys(run, accountId)
        || subscriptions.find(run, accountId).isPresent()
        || charges.hasCharges(run, accountId);
  }

  public int clear(TestRunId run) {
    return receipts.clear(run)
        + keys.clear(run)
        + subscriptions.clear(run)
        + reversals.clear(run)
        + charges.clear(run);
  }

  public int clearAll() {
    return receipts.clearAll()
        + keys.clearAll()
        + subscriptions.clearAll()
        + reversals.clearAll()
        + charges.clearAll();
  }
}
