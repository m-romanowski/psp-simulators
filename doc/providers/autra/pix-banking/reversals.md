# Pix Banking Reversals

| Method | Path                             | Response                                                                              |
|--------|----------------------------------|---------------------------------------------------------------------------------------|
| POST   | `/v1/banking/pix/reversals`      | `200`, the accepted or completed reversal, `422 REVERSAL_REJECTED` with a stored `FAILED` reversal, or `200` with the reversal its key holds |
| GET    | `/v1/banking/pix/reversals/{id}` | `200`, the current reversal                                                           |
| GET    | `/v1/banking/pix/reversals`      | `200`, `{"items":[...]}`                                                              |

All routes use OAuth and standard test-run resolution. The
[POST reference](https://autra.readme.io/reference/post_v1-banking-pix-reversals),
[GET reference](https://autra.readme.io/reference/get_v1-banking-pix-reversals-id),
[listing reference](https://autra.readme.io/reference/get_v1-banking-pix-reversals) and the Pix Banking guide supplied
by Autra describe the public contract. A reversal returns a received Pix in full or in part, several partial reversals
are allowed up to the original amount, and the amount is debited from the account balance.

"Autra answered" marks Autra's written answers to this simulator's questions.

## Request

- `accountUuid` is required and must be the configured Banking account, otherwise `404 ACCOUNT_NOT_FOUND`.
- `amount` follows the charge rule, a positive JSON number with at most 10 integer digits and 2 decimal places,
  otherwise `400 INVALID_AMOUNT`.
- `reason` is `REFUND`, `WITHDRAW_ERROR`, `MED_OPERATIONAL` or `MED_FRAUD`, otherwise `400 INVALID_REASON`.
  `dockReasonCode` is `MD06`, `SL02`, `BE08` and `FR01` respectively.
- The original is a receipt of this account, run and simulator account. `originalBusinessKey` is the paid charge's
  `txId`. One reference decides, in this order: `originalBusinessKey`, then `originalReceivedId`, then
  `originalEndToEnd`; the others are not compared. Without a reference the answer is `400 ORIGINAL_REQUIRED`, and an
  unmatched deciding reference, or an unpaid charge, gives `404 ORIGINAL_NOT_FOUND`.
- `originalReceivedId` is not modelled, because no surface of this simulator publishes such an id. When it decides, the
  answer is `404 ORIGINAL_NOT_FOUND`, and responses omit it. Simulator decision.
- Autra answered: "Each request's amount must not exceed the original. When originalReceivedId is used, a larger amount
  returns 400 AMOUNT_EXCEEDS_ORIGINAL." A deciding `originalReceivedId` answers `404 ORIGINAL_NOT_FOUND` here, so
  `400 AMOUNT_EXCEEDS_ORIGINAL` never occurs. Simulator decision.
- `description` is an optional string. Other fields, non-string references, a NUL character in `description` or a
  reference, and an unreadable JSON object return `400 BAD_REQUEST`. PostgreSQL text cannot hold NUL.

## Rules

Checked under the account lock in one transaction, in this order:

1. Window, counted from the receipt's `paidAt`: `REFUND` after 90 days with `409 REFUND_WINDOW_EXPIRED`,
   `MED_OPERATIONAL` and `MED_FRAUD` after 80 days with `409 MED_WINDOW_EXPIRED`. `WITHDRAW_ERROR` has no window. Autra
   confirmed the start, the lengths and the codes. A closed window stores nothing. Simulator decision. The days are
   24-hour days of the run clock, and the window closes when `now >= paidAt + N days`. Simulator decision.
2. A run clock outside 1970 through 9999, the years an `endToEnd` names, answers `422 END_TO_END_YEAR_OUT_OF_RANGE` and
   stores nothing. Simulator decision.
3. Sum: under Pix rules, the sum of all reversals for one original payment cannot exceed the original amount, as Autra
   answered. The sum of this receipt's unreleased reversals that have not landed or landed `COMPLETED`, an unconfirmed
   one reading `FAILED` included, plus the amount must not exceed the receipt amount. Simulator decision.
4. Balance: the balance must cover the amount, as Autra answered. Acceptance debits the balance. Simulator decision.
   The balance falls only through reversals, which never exceed their receipts, so this rule is reached only after the
   balance is changed outside the API.

Rejection at submission:

- A reversal refused by the sum or the balance is rejected at submission. The POST answers `422` with code
  `REVERSAL_REJECTED` and the reason in `msg`, and the reversal is stored as `FAILED`, as Autra describes. It is never
  executed.
- The `msg` is `The reversals of the original Pix would exceed its amount.` for the sum and
  `The account balance does not cover the reversal amount.` for the balance, wordings Autra does not publish, so both
  are simulator decisions.
- Autra refuses a reversal above the remaining value either at submission or during processing. This simulator always
  rejects it at submission. Simulator decision.
- The sum and the balance are judged at the run clock. A reversal that has landed `FAILED` or `REJECTED` no longer
  counts toward the sum and its amount is available again.

Autra answered: "If the original payment cannot be matched for a reversal, the POST returns 409
ORIGINAL_BUSINESS_KEY_MISSING; in that case, contact us with the charge id." Every receipt here has a `txId`, so
`409 ORIGINAL_BUSINESS_KEY_MISSING` is never answered. Simulator decision.

## Idempotency

- Autra answered: "The key can go in the body field or in the Idempotency-Key header." It must be non-blank, at most
  255 characters and free of NUL, and both, when sent, must be equal, otherwise `400 INVALID_IDEMPOTENCY_KEY`.
  Simulator decision. The key becomes `businessKey`.
- Autra answered: "The same key returns the same reversal (same id) with 200 and its current status, and the reversal
  is executed only once. The body is not compared, so never reuse a key for a different request." A request under a
  key a reversal holds answers `200` with that reversal as GET by id renders it at the run clock, whatever the rest of
  its validated data says. It debits nothing, creates nothing and queues no webhook. A reversal rejected at submission
  is answered the same way, with status `FAILED`.
- The held key is checked after request validation and the Banking account check, and before the original lookup and
  every rule, so a repeat with a malformed field, a NUL or another `accountUuid` still gets that `400` or `404`, and a
  valid repeat is answered whatever the original, the window, the sum or the balance say now. Simulator decision.
- Autra answered: "Scope is per tenant, across all accounts, for the reversals endpoint. Keys do not expire." The key
  belongs to the run, the tenant and the POST reversal operation, separate from charges, and never expires. The run is
  an isolation boundary. Simulator decision. A configured account holds one Banking account and one tenant, each unique
  within its run, and its Banking identity cannot change while it holds charges, so a tenant's reversal keys are those
  of one simulator account and one Banking account. The database enforces one reversal per run, simulator account,
  Banking account and `businessKey`.
- Autra answered: "With concurrent requests using the same key, only one is executed. If a concurrent duplicate
  receives an error, retry with the same key to get the existing record." A request under the key waits for the
  account transaction and then answers the reversal it holds, so a concurrent duplicate receives no error here.
  Simulator decision.
- Without a key, `businessKey` is a generated UUID v4 that no reversal of the tenant holds, drawn under the account lock
  before the scenario decision. The creation is recorded as the first keyed exchange under that value, so a later
  request sending it as the key answers that reversal like any keyed request.
- Refusals by validation, the Banking account, the original lookup, the window and
  `422 END_TO_END_YEAR_OUT_OF_RANGE` hold no key and record no keyed exchange. Autra answered: "The reversal is recorded
  before it is processed, so a missing record means it was not executed." A reversal rejected at submission holds its
  `businessKey` like an accepted one, and its `422` is the first keyed exchange under it.
- The reversal key is a current-state idempotency key, so a repeat is recorded as `OBJECT_ANSWERED_AS_IT_STANDS` and
  never as a replay of the original response. Every keyed exchange of a reversal is recorded under the
  `idempotencyKey` key name, whichever carriage sent it, and keyed history groups it by run, simulator account, Banking
  account and operation.

## Response

`BankingPixReversal`, in this field order: `id`, `accountUuid`, `originalBusinessKey`, `businessKey`, `amount`,
`currency` `BRL`, `reason`, `dockReasonCode`, `status`, `description` when sent, `lastError` when `FAILED` or
`REJECTED`, `createdAt`, `completedAt` when `COMPLETED`, and `failedAt` when `FAILED` or `REJECTED`.

- `completedAt` and `failedAt` are the landing moment, except on an unconfirmed reversal ([Settlement](#settlement)),
  whose `failedAt` is `createdAt` until it lands. Once it lands `FAILED`, its `failedAt` is the landing moment.
- Timestamps use the run clock at microsecond precision.

## Settlement

- An accepted POST answers `200` with `ACCEPTED`, or with `COMPLETED` under a fixed-success rule. The reference lists
  `200` with `SENDING` or `ACCEPTED`. `SENDING` never occurs, because the simulator has no upstream call. Simulator
  decision.
- Autra answered: "If the POST itself returns COMPLETED, no webhook follows; that response is the confirmation." A
  reversal stores whether its POST answered `COMPLETED`. Only a reversal landing `COMPLETED` at acceptance can, and the
  database refuses any other. Simulator decision.
- Each reversal stores the moment it lands and the status it lands as. By default it lands as `COMPLETED` at
  acceptance, so every later read answers `COMPLETED` with `completedAt` equal to `createdAt`. Each reversal also stores
  the status it reads before landing, `ACCEPTED` unless it is unconfirmed. Status is derived from the run clock on each
  read, that status before the landing moment and the landing status from then on. Reads write nothing. A repeated POST
  answers the current state like a read. Simulator decisions.
- The landing status is fixed at acceptance. Only a reversal that will land `COMPLETED` debits the stored balance. A
  reversal that will land `FAILED` or `REJECTED` leaves the stored balance untouched and holds its amount back until it
  lands.
- Projected balance: every balance read, the control route, the Pix Banking screen and the balance rule, is the stored
  balance minus the amounts of reversals that will land `FAILED` or `REJECTED`, are not released, and have not landed
  by the run clock, so the amount returns when such a reversal lands and a read writes nothing. The stored balance never
  falls below zero, and the database refuses it. Simulator decision.
- Release: every reversal POST past request validation, the Banking account check and the held-key check, whatever it
  then answers, a missing original, a closed window, a rejection at submission and an answer before the operation
  included, first records under the account lock that every reversal landed `FAILED` or `REJECTED` by the run clock is
  released. Once set, a release is never undone or moved, and the database refuses it. A released reversal never again
  holds its amount from the balance or counts toward the sum, even when the clock is later pinned before its landing
  and its status reads `ACCEPTED` again, so money a later reversal relied on never returns. Simulator decision.
- A reversal rejected at submission lands `FAILED` at its creation, with `lastError` equal to the `msg` of its `422` and
  `failedAt` equal to `createdAt`. `lastError` equal to `msg` is a simulator decision. It is created released, so it
  never debits the stored balance, holds its amount or counts toward the sum, also when the clock is later pinned before
  its creation and its status reads `ACCEPTED`.
- The charge's ledger and kernel status count `COMPLETED` reversals only. A `FAILED` or `REJECTED` reversal leaves the
  charge as it was.

### Unconfirmed Reversals

An unconfirmed reversal is one accepted under a settling rule with a `fault`. Autra answered: "A 5xx response or a
timeout means the outcome is not confirmed, even if the record shows FAILED. Keep the amount reserved and check GET
/reversals/{id}. pix_reversal.completed is always authoritative: if it arrives, the record moves to COMPLETED regardless
of an earlier status. If an unconfirmed case stays open, send us the reversal id and we'll confirm the final outcome."

- Its record therefore reads `FAILED` until it lands, and then lands `COMPLETED` under a rule without `providerCode`
  and `FAILED` under a rule with one. Simulator decision. The database refuses `FAILED` before landing on any reversal
  that does not land `COMPLETED` or `FAILED` after its acceptance.
- Before it lands, it has `lastError` "The outcome of this reversal is not confirmed yet." and `failedAt` equal to
  `createdAt`, and it lands after `settlesAfterMs`. Simulator decisions, because Autra names neither the text, the
  failure moment nor when it settles.
- Landing `COMPLETED`: it reads `COMPLETED`, with `completedAt` equal to the landing moment, from then on, when its
  `pix_reversal.completed` is sent. It debits the stored balance at acceptance, holds the original from acceptance, is
  never released and is never counted as a landed failure, so its amount stays reserved.
- Landing `FAILED`: it reads `FAILED` with `lastError` equal to the code and `failedAt` equal to the landing moment from
  then on. Like any reversal landing `FAILED`, it leaves the stored balance untouched, holds its amount back until it
  lands, is released afterwards and sends no event.
- Its POST answers what an accepted POST answers, `ACCEPTED`, and never `FAILED`. A fault that still delivers the body,
  `DELAYED_RESPONSE`, `TRUNCATED_BODY` or `CORRUPTED_BODY`, delivers that `ACCEPTED` body as the fault damages it. GET,
  the list, the Payments state, the Pix Banking screen and a repeated POST read the record. Simulator decision, because
  Autra's statement covers a 5xx or a timeout, and a delivered answer carries what the POST answers.
- A tester models Autra's timeout with `DELAYED_RESPONSE` and a `delayMs` above the client's read timeout, because a
  delay the client waits out delivers the `ACCEPTED` answer while the record reads `FAILED`. Simulator decision.
- A reversal started from the Pix Banking screen under such a rule is stored unconfirmed the same way, though no HTTP
  answer is faulted, and the screen reports it started.

## Scenarios

`POST /v1/banking/pix/reversals` is a scenario operation.

- Matching uses the simulator account as `merchantId`, the reversal amount and BRL currency.
- FLOW stories use a stable fingerprint of the run, simulator account, Banking account and `businessKey`, a generated
  one included, apart from the charge's stories. A keyless reversal gets a fresh `businessKey` on each call, so a
  FLOW-keyed story never advances for a client that sends no key.
- Validation, the original lookup and the rules precede the scenario decision, so a rejection at submission consults no
  rule and moves no story.
- A repeat passes through the decision with the held reversal's amount and `businessKey`, and moves a story on as on
  the charge. Unless a rule answers instead of the operation, the repeat answers the reversal's current state, a
  rejection at submission included, and its trail row names the rule that decided it. A failure or settling action
  changes nothing stored on a repeat. Simulator decisions.

| Rule                                       | Effect                                                                                                                                       |
|--------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------|
| none                                       | lands `COMPLETED` at acceptance, answers `ACCEPTED` and sends `pix_reversal.completed` to a matching subscription                           |
| `FIXED_SUCCESS`                            | lands `COMPLETED` at acceptance, answers `200` with `COMPLETED` and `completedAt` equal to `createdAt`; debits, adds the charge's `REFUND` and moves its kernel status like any completed reversal; stores and sends no event |
| `PROCESSING_THEN_TERMINAL`                 | answers `ACCEPTED`, lands after `settlesAfterMs`: without `providerCode` `COMPLETED`, debited at acceptance, holding nothing; with one `FAILED` with `lastError` equal to the code, holding its amount until it lands |
| `PROCESSING_THEN_TERMINAL` with a `fault`  | accepts, then answers the fault; the reversal is [unconfirmed](#unconfirmed-reversals)                                                       |
| `TERMINAL_FAILURE`                         | answers `ACCEPTED`, lands `REJECTED` at acceptance with `lastError` equal to `providerCode`; the stored balance never changes                 |
| transport fault                            | as on the charge POST                                                                                                                        |

Fixed success:

- Simulator decision, because Autra answers a POST either way and a fixed success is the one that confirms in the
  response. A tester posts it to `POST /__simulator/autra/scenarios`:

  ```json
  {"testRunId":"run-1","priority":10,"match":{"operation":"POST /v1/banking/pix/reversals"},"action":{"type":"FIXED_SUCCESS"}}
  ```

- A fixed-success rule naming no operation also applies to the reversal POST, so every reversal it matches is created
  `COMPLETED` with no `pix_reversal.completed`. A story whose last step is a fixed success therefore completes the
  reversal in the response.
- The `psp-5xx-then-success` story is kept per test run and shared by every Autra operation its rules match, so once
  any of them takes the 5xx, every later reversal POST of the run that its rules match and that creates a reversal
  answers `COMPLETED` with no webhook. A repeat of a key a reversal already holds answers that reversal as it stands.
  The preset says so beside its rules.

`PROCESSING_THEN_TERMINAL`:

- This is the only Autra operation that admits this action; every other operation refuses it
  ([Card Payment Status](../acquiring/card-payment-status.md#pending-reversals)).
- With a `fault`, and its `httpStatus` or `delayMs`: without `providerCode` the reversal is debited and stores its event
  at acceptance. With one it lands `FAILED` with that code and is neither debited nor given an event.
- A settling rule's code always lands `FAILED` and never `REJECTED`, as without a `fault`, because only
  `TERMINAL_FAILURE` lands `REJECTED`. Simulator decision.
- A retry under the same key takes the fault again while the rule matches it, and answers `200` with the reversal's
  current state once the rule no longer matches. A tester writes it as a story step, so the retry moves past it, and
  posts it to `POST /__simulator/autra/scenarios`:

  ```json
  {"testRunId":"run-1","priority":10,"story":"unconfirmed-reversal","whenState":"Started","thenState":"retried","match":{"operation":"POST /v1/banking/pix/reversals"},"action":{"type":"PROCESSING_THEN_TERMINAL","settlesAfterMs":30000,"fault":"SERVER_ERROR","httpStatus":503}}
  ```

`TERMINAL_FAILURE`: read at a clock pinned before its acceptance it is `ACCEPTED` and holds its amount, until a reversal
POST made at or after its landing moment, the run clock reading no earlier than its acceptance, releases it.

Failure codes:

- `providerCode` must match `[A-Z][A-Z0-9_]{0,63}` and must not be an acquiring decline code. Autra documents
  `lastError` as free text and publishes no list of values. Simulator decision.
- A reversal failure needs a rule naming `match.operation` `POST /v1/banking/pix/reversals`. A failure rule naming no
  operation is judged by the acquiring decline codes, which the reversal never answers, so such a rule leaves a
  reversal as it would be without it.

Transport faults: an answer before the operation creates no reversal, debit, event or keyed exchange, though the POST
may still release landed failures. A fault after the operation keeps the reversal, its debit and its event, and keyed
history retains the fault. A retry under the same key takes the fault again while the rule matches it, and answers
`200` with the reversal's current state once the rule no longer matches.

## Webhook

- A reversal landing as `COMPLETED` stores one `pix_reversal.completed` event in the transaction that accepts it, with
  the reversal and the debit, also when it lands later, an unconfirmed one included, unless its POST answered
  `COMPLETED`. Autra answered: "No webhook is sent for FAILED or REJECTED." A reversal landing `FAILED` or `REJECTED`,
  and one its POST answered `COMPLETED`, send no event. They also store none, and the database refuses any write that
  gives an event to a reversal its POST answered `COMPLETED`. The guard checks writes, not rows stored before it.
  Simulator decision.
- The Pix Banking guide supplied by Autra names this event and delivers it on the pix-payments webhook. The
  [Outbound Webhooks](https://autra.readme.io/reference/outbound-webhooks) page does not list it and says intermediate
  states, `ACCEPTED` included, send no webhook, consistent with an event sent only on completion.

Payload, the one Autra answered, in its order: `eventId`, `eventType`, `occurredAt`, `tenantId`, `status` `COMPLETED`,
`userDocument`, `ownerId`, `accountUuid`, `endToEnd`, `amount`, `counterpartyName` and `operationData` with `txId`,
`paidAt` and `creditor`.

| Field              | Value                                                                                                                                                                  | Evidence           |
|--------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------|
| `eventId`          | a UUID v7 from the run clock and IdGenerator                                                                                                                           |                    |
| `occurredAt`       | the landing moment                                                                                                                                                     |                    |
| `tenantId`, `accountUuid` | the configured Banking identity                                                                                                                                 |                    |
| `amount`           | written as in the reversal response, a JSON number                                                                                                                     |                    |
| `userDocument`     | the configured `documentId`, the CPF or CNPJ of the account owner; always present, as in Autra's example                                                               | simulator decision |
| `ownerId`          | the configured `ownerId`; always present, as in Autra's example                                                                                                        | simulator decision |
| `endToEnd`         | the reversal's own synthetic 32-character end-to-end id, generated at acceptance like the receipt's from the run clock and IdGenerator. Unique among the run's reversals, and nothing keeps a receipt from drawing the same value. A reversal rejected at submission gets one too | simulator decision |
| `counterpartyName` | the receiver of the refund, the `name` of the original receipt's payer snapshot                                                                                        | simulator decision |
| `operationData.txId`     | the original charge's `txId`                                                                                                                                     | simulator decision |
| `operationData.paidAt`   | the landing moment                                                                                                                                               | simulator decision |
| `operationData.creditor` | the original receipt's payer snapshot, `name`, `document`, `bank`, `branch` and `account`                                                                        | simulator decision |

The three `operationData` sources are simulator decisions because Autra's example names the fields and not their source.

- With `reversal-correlation` incubated ([Incubating Features](account-setup.md#incubating-features)), `operationData`
  also carries `reversalId`, the reversal's `id`, and `idempotencyKey`, the key the client sent. Autra announced both
  fields and has not confirmed them live. Their place after `creditor`, `reversalId` first, and the absence of
  `idempotencyKey` for a keyless reversal are simulator decisions. The feature is read when the event is built, at
  acceptance.
- Autra advises correlating by `accountUuid` and `amount` until `reversalId` is live, and confirming with GET by id,
  which answers the authoritative status.

Delivery:

- Acceptance queues the event for an enabled pix-payments subscription whose eventTypes contain `*`, or
  `pix_reversal.completed` while `reversal-event-filter` is incubated. The feature is read when the event is queued.
  Once it is unlisted, a subscription stored with `pix_reversal.completed` and without `*` receives no further reversal
  event, and explicit scheduling then finds no recipient in it. A subscription that also holds `*` keeps receiving them
  through `*`. Simulator decision.
- The first attempt waits until the landing moment, or follows the retry plan once landed. Without such a subscription
  the reversal and its event still persist, and a later subscription does not backfill.
- Signing, retry, acknowledgement and delivery scenarios are those of `pix_payment.received`
  ([Received Payments](charges.md#received-payments)). A repeated POST queues nothing.
- Explicit scheduling on the reversal's control address queues the stored event again as a new job, with the original
  `eventId` and bytes, to the current matching subscription. Another event type, a reversal its POST answered
  `COMPLETED`, another `reuseEventId`, no matching subscription, a request before the landing moment, or a reversal
  landing `FAILED` or `REJECTED` is refused.

## Reads

- A reversal rejected at submission is read like any other reversal, by id, in the listing, in state reads, on the
  screen and by a POST repeating its key.
- GET by id accepts an optional `accountUuid` query. An unknown or malformed id, another account's reversal, or a
  different or blank `accountUuid` return `404 REVERSAL_NOT_FOUND`.
- Autra answered: "The list endpoint has no businessKey filter. It filters by accountUuid, status, reason and from/to
  (RFC3339, on creation time), and each item includes businessKey. It has no pagination, so use a narrow time window.
  There is no visibility delay." The listing therefore filters by `status` (`SENDING`, `ACCEPTED`, `COMPLETED`,
  `FAILED`, `REJECTED`), `reason`, and `from` and `to` on `createdAt` as RFC3339 date-times with an offset, has no
  pagination, carries `businessKey` on every item, and lists a reversal as soon as it is stored.
- The listing requires `accountUuid`, otherwise `400 BAD_REQUEST`. A different account returns `404 ACCOUNT_NOT_FOUND`.
- `from` is inclusive and `to` exclusive, items are ordered by `createdAt`, then `id`, and an invalid or blank filter
  returns `400 BAD_REQUEST`. Simulator decision.

## Control and State

- A reversal is its own object with control address `pix-banking:reversal:<owner>:<account>:<id>`, using the charge
  address encoding ([Immediate Charges](charges.md#immediate-charges)). State reads, batch reads, object pages and
  reset include it. Reset clears reversals and their events with their charges.
- A reversal belongs to a paid charge of the same Banking account, so the charge check already refuses a Banking
  identity change or account removal while reversals exist.
- Reversal status maps to the kernel status as `SENDING` and `ACCEPTED` to `PROCESSING`, `COMPLETED` to `SUCCEEDED`,
  `FAILED` and `REJECTED` to `FAILED`. Simulator decision.
- A reversal's state names `accountId`, `accountUuid`, `reversalId`, `businessKey`, `endToEnd`, `originalCharge`,
  `originalBusinessKey`, `originalEndToEnd`, `reason`, `createdAt`, and `lastError` once it is `FAILED` or `REJECTED` by
  the run clock. `endToEnd` is not in the `BankingPixReversal` response, because Autra's reference does not list it
  there.
- The paid charge's ledger adds one `REFUND` per `COMPLETED` reversal at its landing moment, naming the reversal. The
  charge's kernel status becomes `PARTIALLY_REFUNDED` while completed reversals sum below its amount and `REFUNDED` when
  they reach it. Simulator decision. The Autra GET charge still answers `COMPLETED` and shows no refunded amount, as
  Autra answered: "GET /v1/banking/pix/charges/{id} keeps its status (COMPLETED) and shows no refunded amount. Track
  refunds through the reversals endpoints."

## Control and UI

- `POST /__simulator/autra/originations` accepts `startedAs=POST /v1/banking/pix/reversals`. Fields are
  `originalEndToEnd`, `amount` and `reason`, and optional `description` and `idempotencyKey`. The selected simulator
  account supplies `accountUuid`.
- The start runs the reversal POST's own use case, so validation, the window, the sum, the balance, idempotency,
  scenarios and the webhook are those of the POST, and a rejection at submission stores its `FAILED` reversal. The
  reversal records the control or UI origin. Autra's refusal is `422` with its HTTP status, code and message.
- The Pix Banking screen at `/ui/x/autra/pix-banking` starts a reversal with the same fields. `reason` suggests the four
  published values and imposes none, so `400 INVALID_REASON` stays reachable. `originalEndToEnd` suggests the
  `endToEnd` of each paid charge the screen lists, and the wizard and the declaration the control route publishes
  suggest those the selected account received. Both still take any value, so `404 ORIGINAL_NOT_FOUND` stays reachable.
- A refusal is drawn on the screen with Autra's code and message. The form that was submitted, charge or reversal, gets
  back its typed field values and its selected simulator account. The other form stays empty with no account selected.
  After a rejection at submission the reversal form, here and in the Start a payment wizard, gets back every value but
  `idempotencyKey`, because the `FAILED` reversal holds that key and a resubmission under it would only answer that
  reversal.
- `whatItLeavesBehind` and the screen state the balance effect. A reversal rejected at submission is answered
  `422 REVERSAL_REJECTED`, is stored `FAILED` and holds nothing. An accepted reversal is debited at acceptance when it
  lands `COMPLETED`, held until it lands `FAILED` and then released, and leaves the balance unchanged when it lands
  `REJECTED`. A reversal answered `COMPLETED` is debited at acceptance and sends no webhook.
- The screen lists the reversals of the selected run, newest first, each with its control address, simulator account,
  Banking account UUID, id, `businessKey`, `endToEnd`, original `endToEnd` and `businessKey`, amount, `reason`, status
  at the run clock, `lastError` once `FAILED` or `REJECTED`, `createdAt` and a link to its object page. The balance it
  shows is the projected balance ([Settlement](#settlement)).
