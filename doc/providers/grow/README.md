# Grow / Meshulam Simulator Contract

The Grow Light API as this simulator serves it: hosted card registration (`chargeType=3`), pre-authorized hold
(`chargeType=2`, J4/J5), stored-card charge, settlement, refund, the callback handshake and the lookups.

| Question                                                                                         | File                                                       |
|--------------------------------------------------------------------------------------------------|------------------------------------------------------------|
| How is a request sent, which credential does each endpoint take, what does an answer look like?  | [transport-and-credentials.md](transport-and-credentials.md) |
| How is a hosted process created, and what does completing the payer page produce?                | [hosted-payment.md](hosted-payment.md)                     |
| How is a saved card charged, how is a lost token charge retraced, which keys does the idempotency inspector show? | [token-charges.md](token-charges.md)       |
| How is a hold settled, when does it expire, how is it voided?                                    | [holds.md](holds.md)                                       |
| What may be refunded, how often, and what does a refund row look like?                           | [refunds.md](refunds.md)                                   |
| What do `getTransactionInfo` and `getPaymentProcessInfo` answer?                                 | [lookups.md](lookups.md)                                   |
| What does a callback carry, must it be approved, how is it resent?                               | [callbacks.md](callbacks.md)                               |
| Which error codes exist, which ones does the simulator emit, how is a decline expressed?         | [errors.md](errors.md)                                     |
| Which native `statusCode` values exist, and which normalized state does each map to?             | [status-mapping.md](status-mapping.md)                     |
| What may a fixture carry, why is there no persona, where does a `cardToken` come from?        | [test-data.md](test-data.md)                               |

## Evidence Classes

Labels in this area, per [Evidence Classes](../../core/README.md#evidence-classes): **rule** (published rule),
**example** (published example: a Grow page or the official Postman collection), **probe** (live probe: 2026-09-15
against `https://sandbox.meshulam.co.il/api/light/server/1.0/` with credentials that match no business, so it shows only
what Grow answers a caller it does not recognise), **decision** (simulator decision), **inference**.

Hebrew strings are wire values and are quoted verbatim. The English beside them is a gloss and is never emitted.

## Terminology: settle versus void

Grow uses "release" for two opposite things: capture (`804`, `808`, `809`, `810`) and ending a hold without payment
("you can release J5 by performing a J4 transaction and an immediate refund"). These files say **settle** for capture
(J4) and **void** for ending a hold. Hebrew texts keep Grow's word.

## Routes

API routes are `POST /api/light/server/1.0/<name>` unless stated otherwise. Grow answers each with HTTP 200
([Authentication and Transport](transport-and-credentials.md#authentication-and-transport)).

| Route                                                               | Credential             | What the simulator does                                                                     | Key deviations and choices                                                                                                    | File |
|---------------------------------------------------------------------|------------------------|---------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------|------|
| `createPaymentProcess`                                              | `userId` + `pageCode`  | creates a process (`chargeType` `2` or `3`) and returns `processId`, `processToken`, `url`  | amount judged first (`707`), then `54`, then `701` with the short wire text                                                   | [hosted-payment.md](hosted-payment.md#create-hosted-payment-process) |
| `GET /far?l=<link>`, `POST /far`                                    | none                   | payer page: paid, declined or abandoned                                                     | the whole page is a decision, because Grow publishes only the URL                                                             | [hosted-payment.md](hosted-payment.md#the-hosted-page-and-what-completing-it-produces) |
| `createTransactionWithToken`                                        | `userId`               | stored-card charge                                                                          | `paymentNum` required (probe), duplicates answered `712` (decision), declines from the published token table                  | [token-charges.md](token-charges.md#create-stored-card-transaction) |
| `getTokenTransactionsByExternalIdentifiers` (trailing `/` accepted) | `userId`               | retraces a token charge by the caller's identifier, from the wire or the **Look a payment up** screen | the response shape is a decision, because Grow publishes none                                                       | [token-charges.md](token-charges.md#retracing-a-token-payment-by-the-callers-own-identifier) |
| `approveTransaction`                                                | `pageCode`             | acknowledges a callback                                                                     | every failure is `180`                                                                                                        | [callbacks.md](callbacks.md#approve-transaction-callback) |
| `GET updateMyUrl?url=` (trailing `/` accepted)                      | none                   | re-sends the newest callback already addressed to `url`                                     | Grow publishes no answer. A url no callback has been addressed to is answered `422` with a `text/plain` diagnostic            | [callbacks.md](callbacks.md#resend-on-demand-updatemyurl) |
| `settleSuspendedTransaction`                                        | `userId`               | captures a hold (J4)                                                                        | ceiling `804` by default and `814` by setting, unknown transaction `813` (decision)                                           | [holds.md](holds.md#settle-suspended-transaction) |
| `refundTransaction`                                                 | `userId` or `pageCode` | refund, which creates a new transaction row                                                 | credential code set by what was sent (`801`, `716` or `724`), excess `105`/`190`/`218` by setting, allowance of 1 or 2 refunds | [refunds.md](refunds.md#refund-transaction) |
| `getTransactionInfo`                                                | `pageCode`             | transaction lookup                                                                          | `716` for every failure                                                                                                       | [lookups.md](lookups.md#get-transaction-info) |
| `getPaymentProcessInfo`                                             | `pageCode`             | process lookup, with a zeroed row for an unpaid process                                     | unknown process `716` by default, `730` by setting                                                                            | [lookups.md](lookups.md#get-payment-process-info) |
| `cancelBitTransaction`                                              | `pageCode`             | refuses every call: `730`, or `54` for a missing field (Bit is out of scope)                | only the Postman path is served, not the portal's `/api/light/andriod/1.0/...`                                                | [holds.md](holds.md#voiding-a-suspended-transaction) |

A route Grow does not serve is answered outside the Grow envelope: see
[Requests Grow Never Read](transport-and-credentials.md#requests-grow-never-read).

## Account Settings

Set per account on the test-run configuration. `userId` and `pageCode` are required, and no two accounts of one run may
name the same value. Both are secret fields: no read, screen or bundle carries them (`GrowAccount.ACCOUNT_FIELDS`).

| Setting                   | Values (default first)                                                           | Governs                                           | File |
|---------------------------|----------------------------------------------------------------------------------|---------------------------------------------------|------|
| `wireForm`                | `LIVE_WIRE`, `PUBLISHED_EXAMPLE`                                                 | the response content type and how Hebrew is escaped | [transport-and-credentials.md](transport-and-credentials.md#content-type-and-hebrew-escaping) |
| `callbackAcknowledgement` | `HTTP_2XX`, `APPROVE_TRANSACTION`                                                | what counts as acknowledging a callback           | [callbacks.md](callbacks.md#acknowledgement-and-resend) |
| `settlementCeiling`       | `FRAME_CAPTURE` (`804`), `THIRTY_PERCENT_ABOVE` (`814`)                          | how far a settlement may exceed the hold          | [holds.md](holds.md#settle-suspended-transaction) |
| `refundAllowance`         | `ONE_REFUND`, `TWO_REFUNDS`                                                      | the number of refunds per transaction             | [refunds.md](refunds.md#refund-transaction) |
| `refundExcessRejection`   | `ORIGINAL_AMOUNT` (`105`), `CHARGE_AMOUNT` (`190`), `TRANSACTION_AMOUNT` (`218`) | the code for an excessive refund                  | [refunds.md](refunds.md#refund-transaction) |
| `merchantBalance`         | `AVAILABLE`, `EMPTY` (`115`)                                                     | whether a refund is funded                        | [refunds.md](refunds.md#refund-transaction) |
| `processLookupRejection`  | `PUBLISHED_EXAMPLE` (`716`), `PUBLISHED_TABLE` (`730`)                           | the code for an unknown process                   | [lookups.md](lookups.md#get-payment-process-info) |
| `captureWindow`           | `P7D`                                                                            | when a settle is answered `803`                   | [holds.md](holds.md#capture-window-and-automatic-void) |
| `automaticVoidAfter`      | `P10D`                                                                           | when a hold becomes `CANCELLED`                   | [holds.md](holds.md#capture-window-and-automatic-void) |

The callback retry plan is the provider setting `webhook.retryPlan`, default `PT0S,PT1S,PT5S,PT30S,PT2M,PT5M`
([Acknowledgement and Resend](callbacks.md#acknowledgement-and-resend)).

## Compatibility Checks

`GrowCompatibilityChecks.all()` ([core rules](../../core/compatibility-checks.md)):

- `createPaymentProcess` success, a scenario decline and a credential failure,
- the callback signature (not applying: Grow signs none),
- the callback resend,
- scenario and fixture creation on the control API,
- the audit trail.

None checks idempotency: its keys are on `createTransactionWithToken`,
which needs a `cardToken` minted by a completed hosted process ([test data](test-data.md)).

## Sources

| Topic                                                              | URL                                                                                                                                                 |
|--------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------|
| Portal                                                             | https://developers.grow.business/                                                                                                                   |
| Payment process overview (redirect carries only `cField` values)   | https://developers.grow.business/reference/the-process                                                                                              |
| J4/J5 overview                                                     | https://developers.grow.business/reference/delayed-payment-overview                                                                                 |
| Create process, token only (`chargeType=3`)                        | https://developers.grow.business/reference/create-payment-process-6                                                                                 |
| Create process, J4/J5 (`chargeType=2`)                             | https://developers.grow.business/reference/create-payment-process-10                                                                                |
| Create process, response examples                                  | https://developers.grow.business/reference/delayed-payment-response                                                                                 |
| Payment link, and the second published `54` example               | https://developers.grow.business/reference/refund-overview-1                                                                                        |
| Token-only callback                                                | https://developers.grow.business/reference/token-server-response                                                                                    |
| J4/J5 callback                                                     | https://developers.grow.business/reference/delayed-payment-callback                                                                                 |
| Create transaction with token, and its responses                  | https://developers.grow.business/reference/create-transaction-with-token-4, https://developers.grow.business/reference/token-transactions-response   |
| Settle suspended transaction, and its responses (`819`)           | https://developers.grow.business/reference/settle-suspended-transaction, https://developers.grow.business/reference/delayed-payment-response-2       |
| Refund overview and refund transaction                             | https://developers.grow.business/reference/refund-overview, https://developers.grow.business/reference/refund-transaction                           |
| Refund responses (second pair, `210`)                              | https://developers.grow.business/reference/response                                                                                                 |
| Cancel Bit transaction                                             | https://developers.grow.business/reference/cancel-bit-transaction                                                                                   |
| Get transaction info, and its responses                            | https://developers.grow.business/reference/get-transaction-info, https://developers.grow.business/reference/response-get-transaction-info           |
| Get payment process info, and its responses                        | https://developers.grow.business/reference/get-payment-process-info, https://developers.grow.business/reference/response-get-payment-info           |
| Approve transaction (regular payment, and payment request)         | https://developers.grow.business/reference/approve-transaction, https://developers.grow.business/reference/approve-transaction-1                    |
| Server-to-server callback (Growin Wallet SDK section)              | https://developers.grow.business/reference/server-to-server-callback                                                                                |
| Generic server response (resend schedule, acknowledgement)         | https://developers.grow.business/reference/server-response-1                                                                                        |
| Per-flow callback pages                                            | https://developers.grow.business/reference/server-response, https://developers.grow.business/reference/payment-request-callback, https://developers.grow.business/reference/recurring-payment-callback |
| Parameter mapping (`StatusCode`, card codes, `TransactionTypeId`)  | https://developers.grow.business/reference/parameter-mapping                                                                                        |
| Error table                                                        | https://developers.grow.business/reference/errors                                                                                                   |
| Sandbox and test cards                                             | https://developers.grow.business/reference/testing-environment                                                                                      |
| Growin wallet SDK                                                  | https://developers.grow.business/reference/growin-wallet-sdk                                                                                        |
| Tokenization overview (token-charge declines)                      | https://developers.grow.business/reference/token                                                                                                    |
| Retrace a token payment                                            | https://developers.grow.business/reference/post_api-light-server-1-0-gettokentransactionsbyexternalidentifiers-1                                   |
| Authentication, and platform guidelines                            | https://developers.grow.business/reference/authentication, https://developers.grow.business/reference/api-guidelines-for-platforms-system-integrators |
| Postman collection                                                 | https://developers.grow.business/reference/postman-collection, https://documenter.gw.postman.com/api/collections/7312873/UVeGrRaX                  |
| WooCommerce plugin guide (the 72-hour J5 figure)                   | https://grow.business/plug-in-settings/                                                                                                             |
| Public sandbox base (probes)                                       | https://sandbox.meshulam.co.il/api/light/server/1.0/                                                                                                |
