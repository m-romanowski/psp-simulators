# Payment Objects

How the control API addresses a provider object, what the state read returns, and the steps a tester takes on an
object: completing its payer page, a provider-side follow-up, and the payment screens.

## Object identity and lists

- An object answers to a set of ids: the one it was created under plus any it has since answered to. The state read
  (`GET /state/{providerObjectId}`) accepts any of them and returns `providerObjectId`, `addressedBy` and `answersTo`.
- Only Worldline objects have more than one id: a Worldline payment answers to the id it was created under plus one
  more per capture or cancel, and every read by id resolves any of them.
- Two objects answering to one id make the read or listing refuse.
- The trail filtered by `providerObjectId` returns rows carrying any id in the set.
- `GET /objects` returns, newest first, exactly what the state read returns for each object, addressed by its creation
  id. Order comes from an arrival column, not a timestamp.
- Stripe charges and ephemeral keys are not on `/ui/objects` or the state read.

## Related Objects

- `relatedObjects` is read back in the order the provider named its entries, because a read, a screen and a control
  answer all print them in that order and an Autra payment names the steps of its timeline there.
- An entry carries a fact a reader correlates the object by, which for some entries is the identifier of another object
  and for others is not: worldline names `authorizationMode` and `statusCategory.statusCode`, autra `installments`,
  `voidRetryable`, `createdAt`, `refundedAmount` and `events.1`, azericard `terminal`, `rrn` and `approval`, and nothing
  of a run can be looked up under any of those.
- Part of the map is client free text answered back (autra `description`, `orderId` and `nickname`, worldline
  `merchantReference` and `merchantCustomerId`, azericard `order`). Every value is printed verbatim and redacted
  nowhere, so a read validates no value here: what may not appear in the map is held by
  `verifyNoPayerUrlAmongRelatedObjects` in the build instead, where refusing cannot fail a tester's page.
- A Grow payment process and the transaction its completion creates are two objects that name each other in
  `relatedObjects` (`processId`, `transactionId`, `refundedTransactionId`, `merchantId`). A process carries no ledger. A
  refund is a transaction row with no token and no `processId`. Processes and transactions share one id namespace per
  test run.

## State response rules

- Amounts are strings in the exact lexical form sent or returned (`"1000"`, `"10.00"` and `"10.0"` differ), with
  `currency` beside them.
- `operations[]` is the monetary record, in `sequence` order. Each entry has `kind` (`AUTHORIZATION`, `CAPTURE`,
  `RELEASE`, `REFUND`), `amount`, `closesAuthorization` (`null` where the kind cannot close one),
  `createdObjectId`, native and normalized status, and a timestamp.
- `createdObjectId` names a second object the operation created (a Grow or Stripe refund, an Azericard `TOKEN`). It
  never names the object itself.
- `derivedBalances` (`capturedAmount`, `refundedAmount`, `capturableRemainder`, `refundableRemainder`) are recomputed
  from `operations[]`.
- `capturableRemainder` is money held and not captured: zero once the authorization is closed. `capturesAccepted` says
  whether a capture would be admitted now. They differ for a Grow hold past `captureWindow` but before
  `automaticVoidAfter`.
- `refundableRemainder` is captures less refunds. `refundsAccepted` says whether a refund would be admitted now. They
  differ for a Grow transaction that has used its refund allowance, and for Worldline, which has no refund.
- An open uncaptured Autra or Azericard hold reports both acceptances `true` and `refundableRemainder` zero: the
  reversal releases the hold.
- Both acceptances are floors: a rule, a ceiling or a decline can still refuse. An object nothing can capture or refund
  reports `false`. A state that contradicts its own balances is refused, not returned.
- Past a Stripe capture window the intent reports `canceled`, `CANCELLED`, remainder zero and `capturesAccepted`
  `false` together.
- `origin` is the surface that created the object: `PROVIDER_API`, `CONTROL_API`, `UI` or `SCHEDULED_JOB`.
- `updatedAt` is the time of the object's last change. A refused operation does not move it and shows only in the audit.
- `hostedSession` is `null` unless a payer finishes the object. Then it carries the account, `party`, `operation`,
  `createdAt`, `expires`, `aPartyIsNamed`, `itExpiresAtAKnownTime` and `itsDeadlineHasPassed`. Where the provider
  publishes no party or no deadline, the field holds the provider's own sentence.
- Status is computed at read time against the run's clock, so an expired object reads as expired without being
  rewritten. The normalized values are in the
  [normalized state vocabulary](README.md#common-normalized-state-vocabulary).

## Hosted completion

`POST /__simulator/{provider}/hosted/{providerObjectId}/complete`.

- `outcome` is `PAID`, `DECLINED` or `ABANDONED`. `card` goes with `PAID` only, and only where the page collects one
  (an Autra Pix does not). It names a published test card or a fixture alias.
- The route and the payer's page run the same code and produce the same object, state and callback.
- Completing a page that already has an outcome is `422`. So is an unknown card. An unknown object is `404`.
- A provider with no payer step refuses in its own words.

## Follow-ups

`POST /__simulator/{provider}/objects/{providerObjectId}/follow-ups/{name}`.

- A follow-up is a provider-side step on an existing object (Autra: `settle` on a Pix). An object offers it by name,
  in the provider's words, only while its state allows it.
- `testRunId` is in the body. An unreadable `testRunId` or a blank name is `400`.
- The provider performs it; what it moves or sends is the provider's own description of it. The answer carries
  `state` and `webhookJobIds`, empty when it queued nothing.
- A name the object does not offer now is `422` in the core's words; the provider is not asked. One the provider
  refuses at the move is `422` in its words. An unknown object is `404`, also when it is gone once moved.
- A provider with no follow-ups offers none, so the core answers every name `422`.

## Payment Screens

- **Starting a payment**: `GET /ui/objects/new` asks which kind of payment, then only for the fields that provider
  reads. `POST /ui/objects/start` runs it. A run with no account is told so first. The same two steps are the
  `originations` routes, which read the same declaration and run the same core port.
- **Acting on a payment**: capture, cancel and refund on the payment, and a callback from its callback panel. Force a
  status, trigger a reconciliation response and mark as unknown are refused.
- **Hosted sessions**: a panel of `/ui/objects` listing the objects a payer finishes, with the `hostedSession` facts.
  Expiry is measured on the run's clock. A creation time is the simulator's own record.
- The payments list carries no account column (`templates/objects.html`).
