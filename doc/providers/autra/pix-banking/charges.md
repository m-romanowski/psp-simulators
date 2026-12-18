# Pix Banking Charges and Received Payments

## Immediate Charges

| Method | Path                                | Response                                       |
|--------|-------------------------------------|------------------------------------------------|
| POST   | `/v1/banking/pix/charges/immediate` | `200`, the created charge or original response |
| GET    | `/v1/banking/pix/charges/{id}`      | `200`, the current charge by native id or txId |

The [POST](https://autra.readme.io/reference/post_v1-banking-pix-charges-immediate) and
[GET](https://autra.readme.io/reference/get_v1-banking-pix-charges-id) references describe the public routes. The
simulator's integration profile:

| Field               | Rule                                                                                                                   | Evidence            |
|---------------------|------------------------------------------------------------------------------------------------------------------------|---------------------|
| `accountUuid`       | the configured Banking account                                                                                         |                     |
| `pixKey`            | an active EVP key of the account                                                                                       |                     |
| `amount`            | positive JSON number in BRL, at most 10 integer digits and 2 decimal places (the BACEN Pix `valor` shape). `20.00` stays `20.00`, `2.0E1` is printed `20` | narrowing: Autra publishes neither limit |
| `idempotencyKey`    | ASCII alphanumeric, 26 to 35 characters, `txId` equals it                                                              |                     |
| `expirationSeconds` | optional positive integer, default 86400                                                                               |                     |
| anything else       | refused                                                                                                                |                     |

- State: `ACTIVE` at creation (simulator decision). At `now >= expiresAt` an unpaid charge reads `EXPIRED`, a paid one
  stays `COMPLETED`.
- Idempotency (simulator decision): the key belongs to the run, simulator account, Banking account and the POST
  immediate operation. Equal validated data returns the original response bytes. Decimal spellings and an explicit
  default expiration count as equal. Different data is `409 IDEMPOTENCY_CONFLICT`. Concurrent calls wait for the
  account transaction.
- Control address `pix-banking:charge:<owner>:<account>:<id>`, canonical base64url UTF-8 segments without padding, used
  by control reads and object pages. A segment containing NUL, or an owner longer than 128 characters (the widest
  account id the store holds), names no charge. Native ids and txIds are not control aliases.
- Codes: [errors.md](errors.md).

### Payer Webview

`qrCode` is a persisted simulator webview URL under `/autra/pix-banking/pay` carrying `testRunId` and the full charge
address, built on `simulator.public-base-url`. It is not a payable Pix BR Code.

- Scanning it opens the charge (amount, state, reference, expiry) with no OAuth bearer. Its Pay button records the
  [received payment](#received-payments).
- Pay reads `testRunId` and `charge` from the query or a form body, because they are the charge's address. The page's
  form posts both in its action's query. A malformed `testRunId` names no charge: the page is `404`, Pay
  `404 CHARGE_NOT_FOUND`.
- Audit: under the charge's run with `OBJECT_CORRELATION` when the charge exists. A well-formed `testRunId` naming no
  charge is filed under that run, a malformed one under the reserved run `UNKNOWN`, both with no resolution rule. A failure
  nothing answered is filed as every such failure is
  ([The trail row of a failure nothing answered](../../../design-constraints/unanswered-requests.md#the-trail-row-of-a-failure-nothing-answered)):
  by its `X-Simulator-Test-Run-Id` header, else under the run the form posts in the query.
- Audit and keyed history redact `qrCode`, here and on Pix Checkout. Provider API responses keep it.

### Control, UI and Scenarios

- `POST /__simulator/autra/originations` takes `startedAs=POST /v1/banking/pix/charges/immediate` with `pixKey`,
  `amount`, `idempotencyKey` and optional `expirationSeconds`. The selected simulator account supplies `accountUuid`. A
  charge needs no acquiring session.
- The Pix Banking screen at `/ui/x/autra/pix-banking` creates charges and lists status, account, amount, reference and
  expiry. Reversals there: [Control and UI](reversals.md#control-and-ui).
- Scenarios on the charge POST and GET: fixed success and transport faults. Business failures follow validation,
  acquiring decline codes and processing scenarios are refused on these operations. Matching uses the simulator account
  as `merchantId`, the amount and BRL. GET also carries the canonical control `providerObjectId`.
- Validation and ownership precede the decision, so a payload conflict is `409` before any scenario. An answer before
  the operation creates no charge or key claim. A fault after creation keeps the charge and its original response for
  replay. Keyed history keeps the fault, audit the delivered response.
- FLOW stories use a fingerprint of the run, simulator account, Banking account and idempotency key, shared by the charge
  POST, GET and payer POST.
- `POST /autra/pix-banking/pay` takes request scenarios, including an error before payment and a disrupted response
  after commit. A caller recovers by retrying Pay or reading the charge.

## Received Payments

Pay and the shared control/UI payer completion record the same payment. Only PAID is offered, and leaving the page changes
nothing. Pay at or after `expiresAt` is `409 CHARGE_EXPIRED`.

- Payment creates one immutable receipt, completes the charge, credits its full amount to the Banking balance and saves a
  `pix_payment.received` event, in one commit with the eligible webhook jobs. The charge ledger records one `CAPTURE`.
- A repeated PAID returns the existing completion with no second credit or delivery. GET answers `COMPLETED`, also after
  expiry. Replaying the charge POST still returns its original `ACTIVE` response.
- A run clock outside 1970–9999, the years an `endToEnd` names, refuses the payment and records nothing (simulator
  decision).
- Synthetic payer: name Simulator Payer, document 00000000000, bank 00000000, branch 0001, account 00000001. The receipt
  snapshots these, `endToEnd` (a synthetic 32-character id), `paidAt` and `eventId` (UUID v7 from the run clock and
  IdGenerator). `paidAt` and `occurredAt` are the payment time. The saved event bytes are kept for retry and redelivery.
- Balance: starts at 0 BRL, scoped by run, simulator account and Banking account UUID.
  `GET /__simulator/autra/accounts/{accountId}/balance?testRunId=...` returns `accountId`, `accountReference` (the
  Banking account UUID), `currency` and `balance`, the [projected balance](reversals.md#lifecycle). The Pix Banking
  screen shows the same.

`pix_payment.received` delivery:

- Queued only for an enabled pix-payments subscription whose `eventTypes` hold `*` or `pix_payment.received`. Without one
  the payment and its event still persist. A later subscription does not backfill.
- Explicit scheduling on a paid charge delivers its saved event, original `eventId` and payload, to the current matching
  subscription. A different `reuseEventId` is refused.
- Retry uses the job's saved target and the current tenant signing secret. A failed delivery leaves the payment
  completed. Delivery scenarios: drop, delay and duplicate, with no second credit.
- What the record withholds: [Recorded Deliveries](webhooks.md#recorded-deliveries).
