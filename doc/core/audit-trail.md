# Audit Trail and Inspectors

The sanitized trail of every exchange (`GET /__simulator/{provider}/audit`, `/ui/audit`), and the screens that read it:
the payment timeline and the idempotency inspector. The correlation inspector is in
[test-runs.md](test-runs.md#correlation-inspector).

## Audit trail

Each row: `auditId`, `resolutionRule`, `direction`, `origin`, `outcome`, `method`, `path`, `status`, `accountId`,
`providerObjectId`, `scenarioId`, `refusal`, `delivered`, sanitized headers and body. `/ui/audit` shows the account and
the scenario id beside each row.

Fields:

- `auditId` is the row's own identity, and `?auditId=` narrows the trail to that one exchange. It is what a cursor
  names, and what the dashboard's traffic rows and the trail's own links address, so an exchange that carries no
  `providerObjectId` is still reachable by one link. A blank one is read as absent and narrows nothing, the way a blank
  `accountId` does. An `?auditId=` longer than 64 code points, the width of the stored column, is `400`, and the refusal
  does not repeat what was sent.
- `outcome` is the provider's verdict and `status` the HTTP status. Both are kept, because Grow answers `200` to
  everything.
- `path` is what the application called: the absolute URL when a route alias matched.
- `origin` is the surface that caused the row. `SCHEDULED_JOB` is a callback attempt. An `?origin=` outside the four
  values is `400`.
- `accountId` is set where exactly one account acted. Rows written before the column existed carry none. An
  `?accountId=` longer than 128 code points is `400`. A blank one is read as absent and filters nothing
  (`AuditQuery.givenOrAbsent`).
- A narrowing holding a NUL, in `auditId`, `accountId`, `method`, `providerObjectId` or `scenarioId`, is `400`. No row
  could carry it. An `after` holding one is a cursor the run does not hold.
- `scenarioId` is set only where a rule decided the exchange. Rule writes and deletes carry `scenarioIds` in the body.
- A secret field, and any field no provider declares, is written `[redacted]`.
- `refusal.subject` is one of `THE_OBJECT` (`providerObjectId`), `NO_OBJECT_ANSWERED_TO` (`field`),
  `SEVERAL_OBJECTS_ANSWERED_TO` (`field`, `howManyAnswered`), `AN_OBJECT_IT_WILL_NOT_NAME` (`inItsOwnWords`) or
  `NO_OBJECT_WAS_NAMED` (`whatItRefusedInstead`). It is `null` on a row that took effect.
- `delivered` is set only on the outbound half of a provider exchange: `transportFault`, `faultPlacement`,
  `declaredContentLength`, `writtenBodyBytes`, `heldForMillis`.

Control and screen actions:

- Every state-changing control or screen action writes one `INBOUND_REQUEST` row. Its `status` is the verdict (`302`
  for a screen's success). Its body says what the action did. `sanitizedHeaders` is `{}`, `outcome` and
  `resolutionRule` are `null`.
- A refused action writes a row too. A `GET`, an unknown provider, and a screen action naming no provider or run write
  none.
- An import's row is filed under the run it writes into, whatever the outcome: `testRunId` in a body, the `into` box
  on a screen, and the run the screen is on when that box is empty. A target that is a name no run may carry files the
  row under `UNKNOWN`, the id this build already uses for a resolution that failed, so one read answers what became of
  an import rather than two. Every row of one carries `into` and `dryRun`, and the secret fields it was given by name,
  whether a box or the provider turned it away.
- A reset's row is written after the clearing, so a reset run holds one row.

Which run a provider request's rows are filed under is in [test-run resolution](test-runs.md#test-run-resolution).

## Payment Timeline

`/ui/timeline` reads one payment by one key. No control route serves it.

- The key is resolved in this order: an object's identity, a related-object field, a callback event or delivery id,
  then a value sent under one of the provider's keys. If two objects carry the key, no timeline is shown.
- The timeline is the audit trail in arrival order. A retry shows its attempt number and the callback's next scheduled
  attempt, and an accepted operation whose response was lost is flagged on its row (`TimelineScreen.Entry`,
  `TimelineScreen.Callback`).
- The ledger and the callbacks are shown in panels beside it (`doc/design-constraints/README.md`, "A timeline is one
  store's order, and the other stores hang off it").
- It carries no account column (`templates/timeline.html`).

Not supported:

- An order or merchant reference, a payment-method token, or a customer id finds a payment only where the provider
  lists that value among the object's related fields. Grow and Stripe list no order reference, and Grow lists no
  `cardToken`.
- A state transition, a callback being scheduled, and an idempotent replay or conflict are not events on the timeline.
  The screen says so. Replays are on `/ui/idempotency`.
- The timeline does not record who took a manual action. The simulator has no users.
- A request is paired with its response by position. The trail does not record the pairing.

## Idempotency Inspector

`/ui/idempotency` and `GET /__simulator/{provider}/idempotency` show, for each key: the provider, the operation, the
key's role, the first request, every replay and its answer, whether state changed, and whether a timeout landed before
or after the operation. The screen has no write, so an established replay cannot be altered. A tester changes a future
answer only by writing a scenario rule.

Each declared key has one role, shown beside its key, and each role a provider lacks is named in that provider's words:

- A true idempotency key replays the original response. Its repeat is `TRUE_IDEMPOTENT_REPLAY`, or
  `CONFLICTING_PAYLOAD` for a different payload.
- A current-state idempotency key runs nothing again and answers the object the first request created, as it stands
  now. Its repeat is `OBJECT_ANSWERED_AS_IT_STANDS`. It ran nothing and is not a replay. A provider that compares
  payloads may still refuse a different one (`CONFLICTING_PAYLOAD`).
- A duplicate-detection key refuses a repeat (`DUPLICATE_KEY_REFUSAL`) or lets it through (`REPEAT_ADMITTED`).
- A correlation key addresses the object it names. Its repeat is `CORRELATED_RETRY`.

A key declares the operations it covers, and a key covering none of them by name covers every operation. One key name
may be declared again for other operations, and a recorded request is read under the declaration of its operation.

| Provider | True idempotency key | Current-state idempotency key | Duplicate or correlation keys | Differing payload under one key |
|---|---|---|---|---|
| Stripe | `Idempotency-Key` | none | — | refused (`doc/providers/stripe/README.md`, "Idempotency") |
| Worldline | `X-GCS-Idempotence-Key` (SDK) and `X-GCS-Idempotency-Key` (signed by non-SDK clients). Both are read | none | `order.references.merchantReference`, `payment.id` (a new one for each operation) | replayed, never a conflict (`doc/providers/worldline/README.md`, "Authentication and Transport") |
| Grow | none | none | `transactionUniqueIdentifier`: any repeat is a duplicate error, never a replay, and it also retraces a lost stored-card charge. `transactionGroupIdentifier`: a duplicate only against a successful payment. `transactionId`/`transactionToken`. A refund has an id and no token | no published rule |
| Autra | `idempotencyKey` on POST immediate charge | `idempotencyKey` and the `Idempotency-Key` header on POST reversal: a repeat answers the reversal as it stands now | `orderId`: a sale `409`. A pre-authorization `409` is released when the attempt fails. Pix Checkout has no key. `paymentId` is used for lookup. `rrn` is used for a reversal. `transactionalToken` is single-use | charge `409 IDEMPOTENCY_CONFLICT`. Reversal and `orderId`: payload not compared (`doc/providers/autra/README.md`, "Idempotency") |
| Azericard | none | none | `TERMINAL`+`ORDER` (last six digits, per terminal, per day), `RRN`, `INT_REF`. Status inquiry uses terminal, order and original type | no published rule |
| Tranzila | none | none | `DCdisable` (create's `user_defined_fields`, a payment page or Hosted Fields parameter), per terminal, `txn_type` and `verify_mode`, 24 hours: a repeat of an approved original is answered as its duplicate and runs nothing, a 3-D Secure completion meeting one included. `reference_txn_id` names the original of a follow-on. `track_id` completes a challenge once | no published rule (`doc/providers/tranzila/README.md`, "Duplicates and DCdisable") |

What a request shows:

- A request's body is its answer's fields as its audit trail row keeps them, with the provider's withheld fields
  redacted, written as JSON. It is not the bytes the client read, and the content type shown is that JSON's. A request
  whose answer was given and not kept says so.
- Its fingerprint is keyed per test run: it tells two requests of one run apart and identifies no input.
- Requests are numbered in the order they were recorded, so a duplicate refusal answered while the request that
  claimed the key was still running appears before that request.
- A key whose request that ran was not recorded is shown with its replays and says that its original was not recorded.
- The inspector names only conditions the provider publishes. A condition that is new to a provider gets its own name.
  Worldline shows no duplicate-key rejection. An Autra `409` names no payment, so the original payment id is shown only
  here, from the simulator's own record (`DUPLICATE_KEY_REFUSAL`), and never on the wire.

Not supported:

- The request fingerprint of each replay appears on the control route, but not on the screen.
- No surface reports "this provider publishes no rule" for a differing payload.
- Grow's `processId`/`processToken` and Azericard's `TERMINAL` are not declared keys. Grow's retrace read writes no keyed
  record.
