# Pix Banking Reversals

| Method | Path                             | Response                                                                              |
|--------|----------------------------------|---------------------------------------------------------------------------------------|
| POST   | `/v1/banking/pix/reversals`      | `200`, the accepted or completed reversal, `422 REVERSAL_REJECTED` with a stored `FAILED` reversal, or `200` with the reversal its key holds |
| GET    | `/v1/banking/pix/reversals/{id}` | `200`, the current reversal                                                           |
| GET    | `/v1/banking/pix/reversals`      | `200`, `{"items":[...]}`                                                              |

Sources: the [POST](https://autra.readme.io/reference/post_v1-banking-pix-reversals),
[GET](https://autra.readme.io/reference/get_v1-banking-pix-reversals-id) and
[listing](https://autra.readme.io/reference/get_v1-banking-pix-reversals) references, the Pix Banking guide supplied by
Autra, and Autra's written answers ("Autra answered"). A reversal returns a received Pix in full or in part. Codes:
[errors.md](errors.md).

## Request and Rules

| Field or rule        | Requirement                                                                                                                        | Refusal                                    | Evidence           |
|----------------------|------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------|--------------------|
| `accountUuid`        | required, the configured Banking account                                                                                           | `404 ACCOUNT_NOT_FOUND`                    | requirement: published schema, refusal: simulator decision |
| `amount`             | the charge rule: positive JSON number, at most 10 integer digits and 2 decimal places                                              | `400 INVALID_AMOUNT`                       |                    |
| `reason`             | one of the four rows below                                                                                                         | `400 INVALID_REASON`                       |                    |
| original reference   | `originalBusinessKey` (the paid charge's `txId`), then `originalReceivedId`, then `originalEndToEnd`. The first present decides and the others are not compared. The original is a receipt of this account, run and simulator account | none: `400 ORIGINAL_REQUIRED`. Unmatched, or an unpaid charge: `404 ORIGINAL_NOT_FOUND` |                    |
| `originalReceivedId` | not modelled, no surface of this simulator publishes such an id, responses omit it                                                 | `404 ORIGINAL_NOT_FOUND` when it decides   | simulator decision |
| `description`        | optional string                                                                                                                    |                                            |                    |
| anything else        | other fields, non-string references, NUL in `description` or a reference, unreadable JSON                                          | `400 BAD_REQUEST`                          |                    |

| `reason`          | `dockReasonCode` | Window from the receipt's `paidAt` | Closed window             |
|-------------------|------------------|------------------------------------|---------------------------|
| `REFUND`          | `MD06`           | 90 days                            | `409 REFUND_WINDOW_EXPIRED` |
| `WITHDRAW_ERROR`  | `SL02`           | none                               |                           |
| `MED_OPERATIONAL` | `BE08`           | 80 days                            | `409 MED_WINDOW_EXPIRED`  |
| `MED_FRAUD`       | `FR01`           | 80 days                            | `409 MED_WINDOW_EXPIRED`  |

Autra confirmed the start, the lengths and the codes. Days are 24-hour days of the run clock. The window closes at
`now >= paidAt + N days`, and a closed window stores nothing (simulator decisions).

Rules, under the account lock in one transaction, in this order:

1. The window above.
2. A run clock outside 1970–9999, the years an `endToEnd` names: `422 END_TO_END_YEAR_OUT_OF_RANGE`, nothing stored
   (simulator decision).
3. Sum: under Pix rules the sum of all reversals for one original payment cannot exceed the original amount (Autra
   answered). Counted:
   this receipt's unreleased reversals that have not landed or landed `COMPLETED`, an unconfirmed one reading `FAILED`
   included, plus the amount, against the receipt amount (simulator decision).
4. Balance: the balance must cover the amount (Autra answered). It falls only through reversals, which never exceed
   their receipts, so this rule is reached only after the balance is changed outside the API.

A reversal refused by the sum or the balance is rejected at submission: `422 REVERSAL_REJECTED`, reason in `msg`, stored
`FAILED`, never executed, as Autra describes. Autra refuses either at submission or during processing, this simulator
always at submission (simulator decision). A `TERMINAL_FAILURE` scenario rule naming `providerCode`
`REVERSAL_REJECTED` rejects a reversal rules 1 to 4 admit the same way ([Scenarios](#scenarios), simulator decision).
The `msg` texts are unpublished (simulator decisions):

- sum: `The reversals of the original Pix would exceed its amount.`
- balance: `The account balance does not cover the reversal amount.`
- a `TERMINAL_FAILURE` scenario rule: `The reversal was rejected at submission.`

The sum and the balance are judged at the run clock. A reversal landed `FAILED` or `REJECTED` no longer counts.

Never answered (simulator decisions):

- `400 AMOUNT_EXCEEDS_ORIGINAL`: Autra answered "When originalReceivedId is used, a larger amount returns 400
  AMOUNT_EXCEEDS_ORIGINAL", but a deciding `originalReceivedId` is `404` here.
- `409 ORIGINAL_BUSINESS_KEY_MISSING`: Autra answered it is returned when "the original payment cannot be matched". Every
  receipt here has a `txId`.

## Idempotency

The key is the body `idempotencyKey` or the `Idempotency-Key` header ("The key can go in the body field or in the
Idempotency-Key header", Autra answered). It becomes `businessKey`.

- Non-blank, at most 255 characters, no NUL. When both are sent they must be equal. Otherwise
  `400 INVALID_IDEMPOTENCY_KEY` (simulator decision).
- Autra answered: "The same key returns the same reversal (same id) with 200 and its current status, and the reversal is
  executed only once. The body is not compared." The answer is the reversal as GET by id renders it at the run clock,
  whatever the rest of the validated request says, a rejection at submission included (`FAILED`), unless a scenario
  rule answers instead of the operation or faults its answer ([Scenarios](#scenarios)). A repeat debits, creates and
  queues nothing.
- The held key is checked after request validation and the Banking account check, and before the original lookup and
  every rule: a malformed repeat or another `accountUuid` still gets its `400` or `404`, and a valid repeat is answered
  whatever the original, window, sum or balance say now (simulator decision).
- Scope: "per tenant, across all accounts, for the reversals endpoint. Keys do not expire" (Autra answered). Here the
  key belongs to the run, the tenant and the POST reversal operation, apart from charges, and never expires. The run is
  an isolation boundary (simulator decision). A tenant here is one simulator account and one Banking account, so the
  database enforces one reversal per run, simulator account, Banking account and `businessKey`.
- Concurrency: Autra answered that only one concurrent request with a key is executed and a duplicate that receives an
  error should retry. Here a request under the key waits for the account transaction and answers the reversal it holds,
  so no duplicate receives an error (simulator decision).
- No key: `businessKey` is a generated UUID v4 no reversal of the tenant holds, drawn under the account lock before the
  scenario decision, and recorded as the first keyed exchange under that value. A later request sending it answers that
  reversal.
- Refusals by validation, the Banking account, the original lookup, the window and `END_TO_END_YEAR_OUT_OF_RANGE` hold
  no key and record no keyed exchange ("a missing record means it was not executed", Autra answered). A rejection at
  submission holds its `businessKey`, and its `422` is the first keyed exchange.
- The key is a current-state key: a repeat is recorded as `OBJECT_ANSWERED_AS_IT_STANDS`, never as a replay. Every keyed
  exchange is recorded under the key name `idempotencyKey`, whichever carriage sent it, grouped by run, simulator
  account, Banking account and operation.

## Response

`BankingPixReversal`, in this order: `id`, `accountUuid`, `originalBusinessKey`, `businessKey`, `amount`, `currency`
`BRL`, `reason`, `dockReasonCode`, `status`, `description` when sent, `lastError` when `FAILED` or `REJECTED`,
`createdAt`, `completedAt` when `COMPLETED`, `failedAt` when `FAILED` or `REJECTED`. `completedAt` and `failedAt` are the
landing moment, except as the [lifecycle](#lifecycle) table says.

`SENDING`, which the reference lists beside `ACCEPTED` for the POST, never occurs: there is no upstream call (simulator
decision).

## Lifecycle

Each reversal stores, at acceptance, the status it reads before landing, the moment it lands and the status it lands as.
Status is derived from the run clock on every read. Reads write nothing, and a repeated POST answers like a read. The landing
status never changes after acceptance. All of this is simulator decision.

| Case                                               | POST answers                          | Reads before landing                                                                    | Lands as, when                                                        | Stored balance     | Amount held until landing | `pix_reversal.completed`                     | Released                                    |
|----------------------------------------------------|---------------------------------------|-----------------------------------------------------------------------------------------|-----------------------------------------------------------------------|--------------------|---------------------------|----------------------------------------------|---------------------------------------------|
| no rule                                            | `200 ACCEPTED`                        | only at a clock pinned before acceptance: `ACCEPTED`                                                | `COMPLETED` at acceptance (`completedAt` = `createdAt`)               | debited at acceptance | no                     | stored at acceptance, sent                   | never                                        |
| `FIXED_SUCCESS`                                    | `200 COMPLETED`, `completedAt` = `createdAt` | only at a clock pinned before acceptance: `ACCEPTED`                                         | `COMPLETED` at acceptance                                             | debited at acceptance | no                     | none, stored or sent                         | never                                        |
| `PROCESSING_THEN_TERMINAL`, no `providerCode`      | `200 ACCEPTED`                        | `ACCEPTED`                                                                              | `COMPLETED` after `settlesAfterMs`                                    | debited at acceptance | no                     | stored at acceptance, first attempt at landing | never                                      |
| `PROCESSING_THEN_TERMINAL`, `providerCode`         | `200 ACCEPTED`                        | `ACCEPTED`                                                                              | `FAILED` after `settlesAfterMs`, `lastError` = the code               | untouched          | yes                       | none                                         | at the first reversal POST after landing     |
| the same with a `fault`, no `providerCode`         | the fault                             | `FAILED`, `lastError` "The outcome of this reversal is not confirmed yet.", `failedAt` = `createdAt` | `COMPLETED` after `settlesAfterMs`, `completedAt` = landing | debited at acceptance | the original is held from acceptance and never released | stored at acceptance, sent on landing | never                       |
| the same with a `fault` and `providerCode`         | the fault                             | as above                                                                                | `FAILED` after `settlesAfterMs`, `lastError` = the code, `failedAt` = landing | untouched  | yes                       | none                                         | at the first reversal POST after landing     |
| `TERMINAL_FAILURE`, a `providerCode` other than `REVERSAL_REJECTED` | `200 ACCEPTED`                        | only at a clock pinned before acceptance: `ACCEPTED`, holding its amount                 | `REJECTED` at acceptance, `lastError` = `providerCode`               | untouched          | only while read before acceptance | none                                 | at a reversal POST at or after landing, the clock no earlier than acceptance |
| rejected at submission (sum, balance, or `TERMINAL_FAILURE` with `REVERSAL_REJECTED`) | `422 REVERSAL_REJECTED`               | only at a clock pinned before its creation: `ACCEPTED`, holding nothing                             | `FAILED` at creation, `lastError` = the `msg`, `failedAt` = `createdAt` | untouched        | no                        | none                                         | created released                             |

The two `fault` rows are the **unconfirmed** reversal. Autra answered: "A 5xx response or a timeout means the outcome is
not confirmed, even if the record shows FAILED. Keep the amount reserved and check GET /reversals/{id}.
pix_reversal.completed is always authoritative: if it arrives, the record moves to COMPLETED regardless of an earlier
status." The text, the failure moment and when it settles are unpublished (simulator decisions).

- The POST of an unconfirmed reversal never answers `FAILED`. A fault that still delivers the body (`DELAYED_RESPONSE`,
  `TRUNCATED_BODY`, `CORRUPTED_BODY`) delivers the `ACCEPTED` body as the fault damages it. GET, the list, the Payments
  state, the screen and a repeated POST read the record. Autra's statement covers a 5xx or a timeout only (simulator
  decision).
- To model Autra's timeout, use `DELAYED_RESPONSE` with a `delayMs` above the client's read timeout: a delay the client
  waits out delivers `ACCEPTED` while the record reads `FAILED` (simulator decision).
- Started from the Pix Banking screen under such a rule, a reversal is stored unconfirmed though no HTTP answer is
  faulted, and the screen reports it started.
- A settling rule's code, `REVERSAL_REJECTED` included, always lands `FAILED`, never `REJECTED`. Only
  `TERMINAL_FAILURE` with a `providerCode` other than `REVERSAL_REJECTED` lands `REJECTED`.

Database guards:

- Only a reversal landing `COMPLETED` at acceptance can be stored as answered `COMPLETED`.
- `FAILED` before landing is refused unless the reversal lands `COMPLETED` or `FAILED` after acceptance.
- An event is refused for a reversal answered `COMPLETED` (a guard on writes, rows stored before it are not checked).
- The stored balance never falls below zero.
- A release is never undone or moved.

Balance and release:

- Every balance read (the control route, the Pix Banking screen, the balance rule) is the **projected** balance: the
  stored balance minus the amounts of unreleased reversals that will land `FAILED` or `REJECTED` and have not landed by
  the run clock.
- Every reversal POST past request validation, the Banking account check and the held-key check, whatever it then
  answers, first marks released, under the account lock, every reversal landed `FAILED` or `REJECTED` by the run clock.
  A released reversal never again holds its amount or counts toward the sum, even when the clock is later pinned before
  its landing and it reads `ACCEPTED` again.
- The charge's ledger and kernel status count `COMPLETED` reversals only ([Control and State](#control-and-state)).

"If the POST itself returns COMPLETED, no webhook follows; that response is the confirmation" (Autra answered): the
`FIXED_SUCCESS` row.

## Scenarios

`POST /v1/banking/pix/reversals` is a scenario operation, posted to `POST /__simulator/autra/scenarios`.

- Matching: the simulator account as `merchantId`, the reversal amount, BRL.
- FLOW stories: a fingerprint of the run, simulator account, Banking account and `businessKey`, a generated one included,
  apart from the charge's stories. A keyless client gets a fresh `businessKey` per call, so its FLOW story never
  advances.
- Validation, the original lookup and rules 1 to 4 of [Request and Rules](#request-and-rules) precede the decision: a
  reversal they refuse consults no scenario rule and moves no story, so a rejection by the sum or the balance answers
  its own `msg` whatever scenario rule would match.
- A `TERMINAL_FAILURE` rule naming `REVERSAL_REJECTED` decides a rejection at submission: it moves its story and its
  trail row names it (simulator decision).
- A repeat passes through the decision with the held reversal's amount and `businessKey` and moves a story on. Unless a
  rule answers instead of the operation, it answers the current state, and its trail row names the deciding rule. A
  failure or settling action changes nothing stored on a repeat (simulator decisions).
- A retry under the same key takes a fault again while the rule matches, and answers `200` with the current state once
  it no longer does. Written as a story step (second example), the rule matches once, so the retry answers the current
  state.

```json
{"testRunId":"run-1","priority":10,"match":{"operation":"POST /v1/banking/pix/reversals"},"action":{"type":"FIXED_SUCCESS"}}
```

```json
{"testRunId":"run-1","priority":10,"story":"unconfirmed-reversal","whenState":"Started","thenState":"retried","match":{"operation":"POST /v1/banking/pix/reversals"},"action":{"type":"PROCESSING_THEN_TERMINAL","settlesAfterMs":30000,"fault":"SERVER_ERROR","httpStatus":503}}
```

- `FIXED_SUCCESS` is the case that confirms in the response, because Autra answers a POST either way (simulator
  decision). A fixed-success rule naming no operation applies to the reversal POST too, so a story ending in a fixed
  success completes the reversal in the response. The `psp-5xx-then-success` story is kept per test run and shared by
  every Autra operation its rules match: once any of them takes the 5xx, every later matching reversal POST that creates
  a reversal answers `COMPLETED` with no webhook. The preset says so beside its rules.
- `PROCESSING_THEN_TERMINAL` is admitted on this operation only. Every other Autra operation refuses it with the core's
  generic refusal on `match.operation`.
- `providerCode` matches `[A-Z][A-Z0-9_]{0,63}` and is not an acquiring decline code. Autra documents `lastError` as free
  text with no list (simulator decision).
- A reversal failure needs `match.operation` `POST /v1/banking/pix/reversals`. A failure rule naming no operation is
  judged by the acquiring decline codes, which the reversal never answers, so it leaves the reversal unchanged.
- Transport faults behave as on the charge POST. An answer before the operation creates no reversal, debit, event or
  keyed exchange, though the POST may still release landed failures. A fault after the operation keeps the reversal, its
  debit and its event, and keyed history keeps the fault.

## Webhook

`pix_reversal.completed` is stored in the transaction that accepts a reversal landing `COMPLETED`, also when it lands
later, unless its POST answered `COMPLETED` ([Lifecycle](#lifecycle)). "No webhook is sent for FAILED or REJECTED"
(Autra answered). The Pix Banking guide supplied by Autra names this event on the pix-payments webhook. The
[Outbound Webhooks](https://autra.readme.io/reference/outbound-webhooks) page does not list it and says intermediate
states, `ACCEPTED` included, send no webhook.

Payload, as Autra answered, in its order: `eventId`, `eventType`, `occurredAt`, `tenantId`, `status` `COMPLETED`,
`userDocument`, `ownerId`, `accountUuid`, `endToEnd`, `amount`, `counterpartyName`, `operationData` (`txId`, `paidAt`,
`creditor`).

| Field                    | Value                                                                                                   | Evidence           |
|--------------------------|---------------------------------------------------------------------------------------------------------|--------------------|
| `eventId`                | UUID v7 from the run clock and IdGenerator                                                              |                    |
| `occurredAt`             | the landing moment                                                                                      |                    |
| `tenantId`, `accountUuid` | the configured Banking identity                                                                        |                    |
| `amount`                 | as in the reversal response, a JSON number                                                              |                    |
| `userDocument`           | the configured `documentId`, the CPF or CNPJ of the account owner (the merchant), always present        | source: simulator decision, presence: Autra's example |
| `ownerId`                | the configured `ownerId`, always present                                                                | source: simulator decision, presence: Autra's example |
| `endToEnd`               | the reversal's own synthetic 32-character id, generated at acceptance from the run clock and IdGenerator. Unique among the run's reversals, and nothing keeps a receipt from drawing the same value. A rejection at submission gets one too | simulator decision |
| `counterpartyName`       | the `name` of the original receipt's payer snapshot, the refund's receiver                              | simulator decision |
| `operationData.txId`     | the original charge's `txId`                                                                            | simulator decision |
| `operationData.paidAt`   | the landing moment                                                                                      | simulator decision |
| `operationData.creditor` | the original receipt's payer snapshot: `name`, `document`, `bank`, `branch`, `account`                  | simulator decision |

Autra's example names the fields, not their sources.

- With `reversal-correlation` incubated ([Incubating Features](account-setup.md#incubating-features)), `operationData`
  also carries `reversalId` (the reversal's `id`) and `idempotencyKey` (the key the client sent), as Autra announced.
  Their place after `creditor`, `reversalId` first, and no `idempotencyKey` for a keyless reversal are simulator
  decisions. The feature is read when the event is built, at acceptance.
- Autra advises correlating by `accountUuid` and `amount` until `reversalId` is live, and confirming with GET by id.

Delivery:

- Queued at acceptance for an enabled pix-payments subscription whose `eventTypes` hold `*`, or `pix_reversal.completed`
  while `reversal-event-filter` is incubated (read when queued). Once the feature is unlisted, a subscription holding
  `pix_reversal.completed` without `*` receives no further reversal event, and explicit scheduling finds no recipient in
  it (simulator decision).
- The first attempt waits until the landing moment, or follows the retry plan once landed. Without a subscription the event still persists. A later
  subscription does not backfill. Signing, retry, acknowledgement and delivery scenarios are those of
  [`pix_payment.received`](charges.md#received-payments). A repeated POST queues nothing.
- Explicit scheduling on the reversal's control address queues the stored event again as a new job, with the original
  `eventId` and bytes, to the current matching subscription. Refused: another event type, a reversal answered
  `COMPLETED`, another `reuseEventId`, no matching subscription, a request before the landing moment, a reversal landing
  `FAILED` or `REJECTED`.

## Reads

Autra answered: "The list endpoint has no businessKey filter. It filters by accountUuid, status, reason and from/to
(RFC3339, on creation time), and each item includes businessKey. It has no pagination, so use a narrow time window. There
is no visibility delay."

- Listing, as the quote says: filters `status`, `reason` and `from`/`to` (RFC3339 date-times with an offset, on
  `createdAt`), no pagination, `businessKey` on every item. A reversal is listed as soon as it is stored.
- Listing, as the listing reference publishes: `status` is one of `SENDING`, `ACCEPTED`, `COMPLETED`, `FAILED`,
  `REJECTED` (published schema). Without `accountUuid` it answers `400` when the possession check is on (published
  rule, no code published).
- Listing, simulator decisions:
  - `accountUuid` always required, absent is `400 BAD_REQUEST`.
  - Another account is `404 ACCOUNT_NOT_FOUND`.
  - `from` inclusive and `to` exclusive.
  - Items ordered by `createdAt`, then `id`.
  - An invalid or blank filter is `400 BAD_REQUEST`.
- GET by id takes an optional `accountUuid` query. An unknown or malformed id, another account's reversal, or a different
  or blank `accountUuid` is `404 REVERSAL_NOT_FOUND`.
- A rejection at submission is read like any reversal: by id, in the listing, in state, on the screen, by a repeated
  POST.

## Control and State

- Control address `pix-banking:reversal:<owner>:<account>:<id>`, encoded as the
  [charge address](charges.md#immediate-charges). State reads, batch reads, object pages and reset include it.
- A reversal belongs to a paid charge of the same Banking account, so the charge check refuses a Banking identity change
  or account removal while reversals exist.

| Reversal status          | Kernel status |
|--------------------------|---------------|
| `SENDING`, `ACCEPTED`    | `PROCESSING`  |
| `COMPLETED`              | `SUCCEEDED`   |
| `FAILED`, `REJECTED`     | `FAILED`      |

Simulator decision.

- State names `accountId`, `accountUuid`, `reversalId`, `businessKey`, `endToEnd`, `originalCharge`,
  `originalBusinessKey`, `originalEndToEnd`, `reason`, `createdAt`, and `lastError` once `FAILED` or `REJECTED` by the
  run clock. `endToEnd` is not in `BankingPixReversal`, because Autra's reference does not list it there.
- The paid charge's ledger adds one `REFUND` per `COMPLETED` reversal at its landing moment, naming the reversal. The
  charge's kernel status becomes `PARTIALLY_REFUNDED` below its amount and `REFUNDED` at it (simulator decision). The
  Autra GET charge still answers `COMPLETED` with no refunded amount: "GET /v1/banking/pix/charges/{id} keeps its status
  (COMPLETED) and shows no refunded amount" (Autra answered).

## Control and UI

- `POST /__simulator/autra/originations` takes `startedAs=POST /v1/banking/pix/reversals` with `originalEndToEnd`,
  `amount`, `reason`, and optional `description` and `idempotencyKey`. The selected simulator account supplies
  `accountUuid`. It runs the POST's own use case (validation, rules, idempotency, scenarios, webhook), a rejection at
  submission stores its `FAILED` reversal, and the reversal records the control or UI origin. Autra's refusal is `422`
  with its HTTP status, code and message.
- The Pix Banking screen at `/ui/x/autra/pix-banking` starts a reversal with the same fields. `reason` suggests the four
  values and imposes none, so `400 INVALID_REASON` stays reachable. `originalEndToEnd` suggests the `endToEnd` of each
  paid charge the screen lists. The wizard and the control route's declaration suggest those the selected account
  received. Any value is still sent, so `404 ORIGINAL_NOT_FOUND` stays reachable.
- A refusal is drawn with Autra's code and message. The submitted form, charge or reversal, gets back its typed values
  and selected account, and the other form stays empty. After a rejection at submission the reversal form, here and in the
  Start a payment wizard, gets back every value but `idempotencyKey`, which the `FAILED` reversal now holds.
- `whatItLeavesBehind` and the screen state the balance effect of the [lifecycle](#lifecycle) case.
- The screen lists the run's reversals newest first: control address, simulator account, Banking account UUID, id,
  `businessKey`, `endToEnd`, original `endToEnd` and `businessKey`, amount, `reason`, status at the run clock,
  `lastError` once `FAILED` or `REJECTED`, `createdAt`, a link to the object page. Its balance is the projected balance.
