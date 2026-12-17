# Pix Banking Charges and Received Payments

## Immediate Charges

| Method | Path                                | Response                                       |
|--------|-------------------------------------|------------------------------------------------|
| POST   | `/v1/banking/pix/charges/immediate` | `200`, the created charge or original response |
| GET    | `/v1/banking/pix/charges/{id}`      | `200`, the current charge by native id or txId |

Both routes use OAuth and standard test-run resolution. A missing or foreign charge returns `404 CHARGE_NOT_FOUND`.
The [POST reference](https://autra.readme.io/reference/post_v1-banking-pix-charges-immediate) and
[GET reference](https://autra.readme.io/reference/get_v1-banking-pix-charges-id) describe the public routes. The
simulator uses this integration profile:

- POST requires the configured `accountUuid`, an active EVP `pixKey`, a positive JSON number `amount` in BRL and an
  ASCII alphanumeric `idempotencyKey` of 26 to 35 characters. `txId` equals that key.
- `amount` has at most 10 integer digits and 2 decimal places, the BACEN Pix `valor` shape. Autra publishes neither
  limit, so this is a simulator narrowing. A plain decimal keeps its decimal places, `20.00` stays `20.00`. An exponent
  form is printed as a plain decimal, `2.0E1` as `20`.
- `expirationSeconds` is a positive integer, defaulting to 86400. Unsupported timestamps return `400 INVALID_EXPIRATION`.
  Extra fields are refused.
- The initial state is `ACTIVE`. At `now >= expiresAt`, GET reports `EXPIRED` for an unpaid charge. Paid charges remain
  `COMPLETED`. Timestamps use the run clock at microsecond precision.
- The key belongs to a run, simulator account, Banking account and POST immediate operation. Equal validated data returns
  the original response bytes. Decimal spellings and an explicit default expiration are equivalent. Different data
  returns `409 IDEMPOTENCY_CONFLICT`. Concurrent calls wait for the account transaction.
- Control reads and object pages use `pix-banking:charge:<owner>:<account>:<id>`, with canonical base64url UTF-8
  segments without padding. A segment containing NUL names no charge, and neither does an owner longer than 128
  characters, the widest account id the store holds. Native ids and txIds are not control aliases. QR links retain the
  test run and full address.
- Reset clears charges and their history. Runtime charges prevent changing the Banking identity or removing the
  account. Configuration remains.

Input failures return `400 BAD_REQUEST`, `INVALID_AMOUNT`, `INVALID_PIX_KEY`, `INVALID_EXPIRATION` or
`INVALID_IDEMPOTENCY_KEY`. An unowned request account returns `404 ACCOUNT_NOT_FOUND`. These error choices, immediate
activation and the replay policy are simulator decisions.

### Payer Webview

`qrCode` is a persisted simulator webview URL under `/autra/pix-banking/pay`, containing `testRunId` and the complete
charge address. It is not a payable Pix BR Code.

- Rendering it as a QR and opening the scanned URL displays that charge: amount, state, reference and expiry. Its Pay
  button completes the payment ([Received Payments](#received-payments)).
- The public URL uses `simulator.public-base-url`. The payer page requires no OAuth bearer.
- Pay reads `testRunId` and `charge` as published parameters, from the query or a form body, because they are the
  charge's address. The page's form posts both in its action's query.
- A malformed `testRunId` names no charge. The page answers `404` and Pay answers `404 CHARGE_NOT_FOUND`.
- Pay is audited under the charge's run with `OBJECT_CORRELATION` when the charge exists. A well-formed `testRunId`
  naming no charge is audited under that run with no resolution rule, and a malformed one under the reserved run
  `UNKNOWN` with no resolution rule.
- A failure nothing answered on Pay is filed as every such failure is
  ([A failure nothing answered leaves one row on the trail](../../../design-constraints/README.md#a-failure-nothing-answered-leaves-one-row-on-the-trail)):
  by its `X-Simulator-Test-Run-Id` header, and with no header under the run the page's form posts in the query.
- Audit and keyed history redact `qrCode`, including the same field on Pix Checkout. Provider API responses retain it.

### Control, UI and Scenarios

`POST /__simulator/autra/originations` accepts `startedAs=POST /v1/banking/pix/charges/immediate`. Fields are `pixKey`,
`amount`, `idempotencyKey` and optional `expirationSeconds`. The selected simulator account supplies `accountUuid`. A
charge needs no acquiring session. The Pix Banking screen at `/ui/x/autra/pix-banking` creates charges and lists their
status, account, amount, reference and expiry. Its reversal form and list are in
[Control and UI](reversals.md#control-and-ui), its key suggestions in
[One-Time Setup](account-setup.md#one-time-setup).

Scenarios support `POST /v1/banking/pix/charges/immediate` and `GET /v1/banking/pix/charges/{id}`:

- Both support fixed success and transport faults. Business failures follow validation, acquiring decline codes and
  processing scenarios are rejected on these operations.
- Matching uses the simulator account as `merchantId`, amount and BRL currency. GET also carries the canonical control
  `providerObjectId`.
- Validation and ownership precede the scenario decision. A payload conflict returns 409 before a scenario runs.
- An answer before the operation creates no charge or key claim. A fault after creation preserves the charge and the
  original response for replay. Keyed history retains the transport fault, audit records the delivered response.
- FLOW stories use a stable fingerprint of the run, simulator account, Banking account and idempotency key, shared
  across charge POST, GET and payer POST.
- `POST /autra/pix-banking/pay` supports request scenarios, including an error before payment and a disrupted response
  after commit. A caller can retry payment or read the charge to recover its state.

Reversal scenarios: [Scenarios](reversals.md#scenarios).

## Received Payments

The charge QR opens the payer webview. Its Pay button and the shared control/UI payer completion record the same
payment. Only PAID is offered. An unpaid charge expires at expiresAt. Leaving the page changes no state. Payment at or
after expiresAt is refused.

- Payment creates one immutable receipt, completes the charge, credits its full amount to the Banking balance and saves
  a `pix_payment.received` event. These writes and eligible webhook jobs commit together.
- Repeated PAID returns the existing completion without another credit or automatic delivery.
- GET returns COMPLETED after payment, including after expiry. Replaying charge creation still returns its original
  ACTIVE response.
- A run clock outside 1970 through 9999, the years an endToEnd names, refuses the payment and records nothing.
  Simulator decision.

Balance:

- Balances start at 0 BRL and are scoped by run, simulator account and Banking account UUID.
- `GET /__simulator/autra/accounts/{accountId}/balance?testRunId=...` returns accountId, accountReference, currency and
  balance. accountReference is the Banking account UUID. The Pix Banking screen shows the same balance. Reversals and
  the projected balance: [Settlement](reversals.md#settlement).
- Reset removes receipts, events and balances.
- The charge ledger records one CAPTURE for the received amount, and one REFUND per completed reversal
  ([Control and State](reversals.md#control-and-state)).

Synthetic payer: name Simulator Payer, document 00000000000, bank 00000000, branch 0001 and account 00000001. The
receipt snapshots those values, endToEnd, paidAt and eventId. endToEnd is a synthetic 32-character identifier. eventId is
a UUID v7 generated from the run clock and IdGenerator. paidAt and occurredAt use the payment time. The saved event bytes
are retained for retry and redelivery.

`pix_payment.received` delivery:

- Payment queues a webhook only for an enabled pix-payments subscription whose eventTypes contain `*` or
  `pix_payment.received`. Without one, payment and its event still persist. Registering a subscription later does not
  backfill events.
- Explicit scheduling on a paid charge delivers its saved event to the current matching subscription, with the original
  eventId and payload. A different reuseEventId is refused.
- Retry uses the job's saved target and the current tenant signing secret. A delivery failure leaves the payment
  completed.
- Webhook delivery scenarios support drop, delay and duplicate without another credit.
- What the recorded delivery withholds: [Recorded Deliveries](webhooks.md#recorded-deliveries).
