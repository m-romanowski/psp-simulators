# Configuration

What `PUT /__simulator/{provider}/config` writes: accounts, callback targets, route aliases, run-wide settings and the
clock. Route aliases are in [test-runs.md](test-runs.md#route-aliases).

## PUT /config

- `accounts[]`: `accountId` is a caller-chosen label, trimmed at both ends, case kept. It holds no NUL and at most 128
  code points, the width of every account column, or it is `400`. So does a webhook target's `accountId`
  (`TheAccountARowNames`). `configuration` is a flat map of strings the provider owns. An unknown key is `422` naming
  `accounts[i].configuration.<key>`. So is a value holding a NUL, refused before the provider reads it, because
  PostgreSQL text cannot hold one. A webhook target's `url` holding a NUL is `400`.
- Accounts, callback targets, route aliases and settings **merge**: named ones are created or replaced, others are left
  alone. A payload naming one account twice is refused.
- The `clock` block **replaces**: `"clock": {}` returns the run to the host clock, and no `clock` block leaves it alone.
- A webhook target names an `accountId` and a URL, and carries no signing material.
- Reset never touches configuration.
- A refused call configures nothing: the clock, the run, accounts, targets, aliases and settings are written in one
  transaction, after the refusal is decided.

## Account Keys per Provider

The keys each provider reads (values listed default first):

| Provider    | Key                                     | Meaning                                                                                                 |
|-------------|-----------------------------------------|---------------------------------------------------------------------------------------------------------|
| `grow`      | `userId`                                | required, unique in the run. Authenticates `createPaymentProcess` (with `pageCode`), `createTransactionWithToken`, `settleSuspendedTransaction`, `getTokenTransactionsByExternalIdentifiers`, and `refundTransaction` (either credential) |
| `grow`      | `pageCode`                              | required, unique in the run. Authenticates `createPaymentProcess` (with `userId`), `approveTransaction`, `getTransactionInfo`, `getPaymentProcessInfo`, `cancelBitTransaction`, and `refundTransaction` (either credential). `updateMyUrl` reads no credential |
| `grow`      | `wireForm`                              | `LIVE_WIRE` or `PUBLISHED_EXAMPLE`: the response content type and how Hebrew is escaped                   |
| `grow`      | `callbackAcknowledgement`               | `HTTP_2XX` or `APPROVE_TRANSACTION`                                                                     |
| `grow`      | `settlementCeiling`                     | `FRAME_CAPTURE` or `THIRTY_PERCENT_ABOVE`                                                               |
| `grow`      | `refundAllowance`                       | `ONE_REFUND` or `TWO_REFUNDS`                                                                           |
| `grow`      | `refundExcessRejection`                 | `ORIGINAL_AMOUNT`, `CHARGE_AMOUNT` or `TRANSACTION_AMOUNT`                                              |
| `grow`      | `merchantBalance`                       | `AVAILABLE` or `EMPTY`                                                                                  |
| `grow`      | `processLookupRejection`                | `PUBLISHED_EXAMPLE` or `PUBLISHED_TABLE`                                                                |
| `grow`      | `captureWindow`                         | ISO-8601 duration, positive, at most 365 days, whole microseconds, `P7D`                                |
| `grow`      | `automaticVoidAfter`                    | ISO-8601 duration, positive, at most 365 days, whole microseconds, `P10D`                               |
| `azericard` | `terminalId`                            | required, the `TERMINAL`, at most 32 characters, unique in the run                                      |
| `azericard` | `apiKey`                                | required, the merchant's RSA public key (PEM) that request `P_SIGN` is verified against                 |
| `azericard` | `apiSecret`                             | required, the gateway's RSA private key (PEM) that answers are signed with                             |
| `azericard` | `azericard.duplicate-response-code`     | the `RC` a duplicate `ORDER` gets, `-1`                                                                 |
| `azericard` | `azericard.partial-completion`          | `CLOSES_THE_AUTHORIZATION` or `LEAVES_THE_REMAINDER_CAPTURABLE`                                         |
| `azericard` | `azericard.callback-signature`          | `VALID`, `CORRUPTED` or `ABSENT`                                                                        |
| `autra`     | `clientId`, `clientSecret`              | required, the HTTP Basic credential of `POST /v1/oauth/token`. `clientId` unique in the run             |
| `autra`     | `documentId`                            | required, the merchant's CPF or CNPJ, digits only, at most 32, unique in the run                        |
| `autra`     | `autra.oauth-failure`                   | `BAD_REQUEST_WITH_ERROR_STRING` or `UNAUTHORIZED_INVALID_CLIENT`                                        |
| `autra`     | `autra.oauth-field-casing`              | `CAMEL_CASE` or `SNAKE_CASE`                                                                            |
| `autra`     | `autra.pre-authorization-request-shape` | `PUBLISHED_SCHEMA` or `PUBLISHED_GUIDE_EXAMPLE`                                                         |
| `autra`     | `autra.void-request-shape`              | `PUBLISHED_SCHEMA` or `PUBLISHED_GUIDE_EXAMPLE`                                                         |
| `autra`     | `autra.authorizer-rejected-message`     | the `msg` of an `AUTHORIZER_REJECTED` decline, `NN - text`                                              |
| `autra`     | `autra.merchant-not-found-status`       | `NOT_FOUND`, `FORBIDDEN` or `UNPROCESSABLE`                                                             |
| `autra`     | `autra.sale-decline-status`             | `TWO_HUNDRED_WITH_ERRORS` or `UNPROCESSABLE_WITH_ERRORS`                                                |
| `autra`     | `autra.acquirer-transaction-identifier` | `REPORTED` or `NOT_REPORTED`: whether the acquirer names the transaction `trackingNumber` and `nsu` carry |
| `autra`     | `webhookSecret`                         | optional initial tenant secret, at least 32 characters. Banking subscription PUT can rotate it          |
| `stripe`    | `secretKey`                             | required, `sk_test_...`, at most 255, unique in the run. The only thing a request carries its account on |
| `stripe`    | `captureWindow`                         | required, ISO-8601 duration, at least one microsecond, at most 365 days. No default                     |
| `stripe`    | `refundStatus`                          | `succeeded`, `pending`, `requires_action`, `failed` or `canceled`: where a refund comes to rest         |
| `stripe`    | `apiVersion`                            | a version from `2025-03-31.basil` to `2026-10-28.endive`. Empty takes `2026-10-28.endive` and keeps it  |
| `stripe`    | `webhookSecret`                         | optional, `whsec_...`, at most 255. Absent means no `Stripe-Signature`                                  |
| `stripe`    | `webhookSignature`                      | `VALID` or `CORRUPTED`. Needs `webhookSecret`                                                           |
| `stripe`    | `webhookTimestampAge`                   | ISO-8601 duration, `PT0S`, at most 365 days. Needs `webhookSecret`                                     |
| `worldline` | `merchantId`                            | required, the PSPID, one path segment (no `/`, `?` or `#`), at most 128 code points, unique in the run  |
| `worldline` | `apiKey`                                | required, unique in the run                                                                             |
| `worldline` | `apiSecret`                             | required, the HMAC-SHA256 key                                                                           |
| `worldline` | `worldline.signed-path-version`         | `V2_AS_THE_SCHEMA_AND_THE_PROPERTY_TABLE_PUBLISH_IT` or `V1_AS_THE_WORKED_EXAMPLES_SIGN_IT`             |
| `worldline` | `worldline.capture-landing`             | `CAPTURED_9`, `CAPTURE_REQUESTED_91` or `PENDING_CAPTURE_9`                                             |
| `worldline` | `worldline.authentication`              | `THE_SIGNATURE_IS_VERIFIED` or `THE_SIGNATURE_IS_NOT_VERIFIED` (permissive auth)                        |

Secret fields, which no read, screen or bundle carries: grow `userId` and `pageCode`, azericard `apiSecret`, autra
`clientSecret` and `webhookSecret`, stripe `secretKey` and `webhookSecret`, worldline `apiSecret`.

## Provider settings

`settings` holds run-wide knobs. The only key is `webhook.retryPlan`: comma-separated ISO-8601 durations, one per
attempt, none negative, at most 20.

| Provider                            | Declares `webhook.retryPlan` | Default plan                                                           |
|-------------------------------------|------------------------------|------------------------------------------------------------------------|
| `grow`                              | yes                          | 6 attempts: `PT0S,PT1S,PT5S,PT30S,PT2M,PT5M`                           |
| `autra`                             | yes                          | 16 attempts: `PT0S`, ten of `PT1M`, five of `PT10M`                    |
| `stripe`, `azericard`, `worldline`  | no, so setting it is `422`   | `simulator.webhook.retry-delays`: 5 attempts, `PT0S,PT1S,PT5S,PT30S,PT2M` |

- A key the provider does not declare is `422` naming the key. A bad value is refused by position, as in
  `settings.webhook.retryPlan[1]`.
- `/ui/configuration` offers one field per setting the chosen provider declares, and submits it to
  `POST /ui/configuration/settings`, which writes what `PUT /config` writes and refuses what it refuses. A field handed
  back unchanged, carrying the default of a setting the run has not set, writes nothing. Emptying a field is refused,
  like `PUT /config` with an empty value: nothing returns a setting to the provider's default but typing it.
- Settings merge. No route removes one. Reset leaves them.
- A delivery keeps the plan it was scheduled with.

## Clock

The clock belongs to the run, not to a provider, so it moves every provider in that run. Scheduled deliveries and
provider signatures use it. `/ui/configuration` shows the run's effective clock.

- Pin it with `clock.fixedNow` on `PUT /config`.
- `POST /clock/advance` takes `advanceBy` and answers `advancedBy`, `movedFrom` and `now`. Every jump is audited.
- An unpinned run cannot be advanced: `409`, naming `clock.fixedNow`.
- `advanceBy` must be positive: `400`.
- Advances accumulate.
- Every deadline is compared with the run's clock when the object is next read or used. Nothing expires an object
  directly. To expire a session, a hold or a token, make a callback due, or advance the retry queue: pin the clock,
  create the object, then advance past its deadline. There is no separate expiry control, on purpose.
- `clock.timezone` and `clock.maxSkewSeconds` are accepted by the schema and read by nothing. Only `fixedNow` has an
  effect (`kernel/clock/DeclaredClock.java`).
