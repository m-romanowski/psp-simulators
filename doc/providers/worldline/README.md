# Worldline Direct Simulator Contract

The vendor contract for the Worldline **Direct** Server API (`docs.direct.worldline-solutions.com`, major version `v2`,
Java SDK namespace `com.onlinepayments`), and what this simulator answers on each route. Worldline **Connect** / Global
Collect (`docs.connect.worldline-solutions.com`) is a different product. It shares the `X-GCS-` prefix and the
`errorId`/`errors[]` envelope but not its webhook transport or retry schedule. Anything sourced from Connect is marked.

Each statement names its evidence class ([Evidence Classes](../../core/README.md#evidence-classes)). "Published schema"
is the machine-readable contract. "Published rule" and "published example" are the prose pages. No live probe: the
payment endpoints need merchant credentials.

| Question                                                                    | File                                                             |
|-----------------------------------------------------------------------------|------------------------------------------------------------------|
| How do I sign a request, which headers, how does the idempotence key behave? | [authentication-and-transport.md](authentication-and-transport.md) |
| How does the hosted tokenization session, its payer page and its token work? Which personas are seeded? | [hosted-tokenization.md](hosted-tokenization.md)                 |
| What does a hosted checkout look like (not served)?                         | [hosted-checkout.md](hosted-checkout.md)                         |
| How do I create a payment from a token, and what about 3-D Secure and approval? | [payments.md](payments.md)                                       |
| How do capture, cancel and refund behave, and how are payment ids minted?   | [maintenance-operations.md](maintenance-operations.md)           |
| Which native status maps to which normalized state, and which codes are published? | [statuses.md](statuses.md)                                       |
| What does an error body look like, and which status and `errors.id` does each case answer? | [errors.md](errors.md)                                           |
| What does Worldline publish about webhooks (not served)?                    | [webhooks.md](webhooks.md)                                       |

## Routes

| Route                                                        | What the simulator does                                                                                     | Key deviations                                                                                                                  |
|--------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------|
| [`POST /v2/{merchantId}/hostedtokenizations`](hosted-tokenization.md#create-hosted-tokenization) | `200` with `hostedTokenizationId`, `hostedTokenizationUrl`, `partialRedirectUrl`. Session lives 3 hours      | both URLs name this simulator's page, not the vendor's host. `partialRedirectUrl` keeps the published double slash. No payer is declined |
| [`GET`/`POST /hostedtokenization/tokenization/form/{id}`](hosted-tokenization.md#the-hosted-tokenization-page) | the payer page at `hostedTokenizationUrl`: pick a test card and store it, or leave                          | the whole page is a simulator decision |
| [`GET /v2/{merchantId}/hostedtokenizations/{id}`](hosted-tokenization.md#get-hosted-tokenization) | `200` with `token` and `tokenStatus` once finished, `200 {}` before                                         | tokens are never temporary. Unknown session is `404` with the unknown-payment `errorCode` and no `errors.id`                     |
| [`POST /v2/{merchantId}/payments`](payments.md#create-payment-with-stored-token) | `201`, `createPaymentResponse`, `Location` header. `token` or `hostedTokenizationId`. `402` on decline      | omitted `authorizationMode` is treated as `FINAL_AUTHORIZATION` (inference). Both instruments at once refused                   |
| [`POST /v2/{merchantId}/payments/{paymentId}/capture`](maintenance-operations.md#capture-payment) | `201`, `captureResponse`, new `payment.id`                                                                  | landing status is `worldline.capture-landing`. Response body is an inference                                                    |
| [`POST /v2/{merchantId}/payments/{paymentId}/cancel`](maintenance-operations.md#cancel-payment) | `200`, `cancelPaymentResponse` at `CANCELLED` / `UNSUCCESSFUL` / `6`                                        | only the whole remaining amount. Never `61`. Amount read at the root or under `order`                                           |
| [hosted checkout](hosted-checkout.md), [refund](maintenance-operations.md#refund-payment), [`GET` payment / details / captures / refunds](maintenance-operations.md#payment-reads), [webhooks and webhook test routes](webhooks.md), [approval](payments.md#approval-has-no-endpoint) | **not served**                                                         | every payment reports `refundsAccepted` `false`                                                                                 |

## Account Settings

`merchantId` (the PSPID), `apiKey` and `apiSecret` are required. `merchantId` and `apiKey` are unique in the run.
`apiSecret` is the HMAC-SHA256 key and a [secret field](../../core/configuration.md#account-keys)
(`WorldlineMerchant.ACCOUNT_FIELDS`).

`merchantId` is at most 128 code points and one path segment, with no `/`, `?` or `#` (**simulator decision**: the
simulator puts it in the path, where such a character would address another route. Worldline publishes no shape for it).

| Setting                          | Values (default first)                                                                                  | Chooses between                                                     |
|----------------------------------|---------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------|
| `worldline.signed-path-version`  | `V2_AS_THE_SCHEMA_AND_THE_PROPERTY_TABLE_PUBLISH_IT`, `V1_AS_THE_WORKED_EXAMPLES_SIGN_IT`                | `v2` or `v1` inside the signed string, routing is always `v2`       |
| `worldline.capture-landing`      | `CAPTURED_9`, `CAPTURE_REQUESTED_91`, `PENDING_CAPTURE_9`                                               | the four publications of a successful capture's status              |
| `worldline.authentication`       | `THE_SIGNATURE_IS_VERIFIED`, `THE_SIGNATURE_IS_NOT_VERIFIED`                                            | simulator decision: permissive auth for local tests. `apiKey` must still name the account |
| `settings.webhook.retryPlan` (run setting) | not declared: setting it is `422` ([provider settings](../../core/configuration.md#provider-settings)) | none: no webhook is scheduled ([webhooks.md](webhooks.md)) |

## Vendor Contradictions and Gaps

| Contradiction or gap                                                     | Readings                                                                                       | Simulator                              | Detail |
|--------------------------------------------------------------------------|------------------------------------------------------------------------------------------------|----------------------------------------|--------|
| signed path version                                                      | `v1` / `v2`                                                                                    | `worldline.signed-path-version`        | [Signing Contradictions](authentication-and-transport.md#signing-contradictions) |
| idempotence-key header                                                   | `X-GCS-Idempotence-Key` / `X-GCS-Idempotency-Key`                                              | both read                              | [Idempotency](authentication-and-transport.md#idempotency) |
| cancel and refund amount location                                        | root `amountOfMoney` (schema, SDK) / `order.amountOfMoney` (maintenance page)                  | both read on cancel                    | [Cancel Payment](maintenance-operations.md#cancel-payment) |
| successful capture status                                                | four publications, three answers                                                               | `worldline.capture-landing`            | [Capture Landing](statuses.md#capture-landing) |
| webhook delivery shape                                                   | bare array / bare object                                                                       | not served                             | [Envelope and Events](webhooks.md#envelope-and-events) |
| `payment.created` pairing                                                | `CREATED` / `0` ("Messages") or `5` ("Status Changes")                                         | not served                             | [Envelope and Events](webhooks.md#envelope-and-events) |
| `REVERSED` as a category                                                 | absent from the definition list / present in tables and schema                                 | not emitted                            | [statusCategory and REVERSED](statuses.md#statuscategory-and-reversed) |
| operation list name                                                      | `Operations` / `operations`                                                                    | not served                             | [Payment Identifiers](maintenance-operations.md#payment-identifiers-and-the-operation-list) |
| category of codes `61` and `62`                                          | `UNSUCCESSFUL` (`GetPayment` table) / `PENDING_MERCHANT` (`CancelPayment` table)              | not emitted                            | [Where Worldline's Publications Disagree](statuses.md#where-worldlines-publications-disagree) |
| codes of `CANCELLED`. Categories of `REDIRECTED`, `REFUND_REQUESTED`, `REFUNDED`. Status of code `9` | `GetPayment` or `RefundPayment` table / status prose, `GetHostedCheckoutStatus` table or the direct-sale row | cancel `CANCELLED` / `UNSUCCESSFUL` / `6`, `SALE` `CAPTURED` / `COMPLETED` / `9`, the others not emitted | [Where Worldline's Publications Disagree](statuses.md#where-worldlines-publications-disagree) |
| `CANCELLATION_REJECTED`                                                  | on the statuses page (`63`), in **no schema enum**                                             | status known to the mapping            | [Published Statuses](statuses.md#published-statuses) |
| webhook signature header names                                           | withheld by Direct docs                                                                        | not served                             | [Webhook Headers Named Only in Worldline's SDKs](webhooks.md#webhook-headers-named-only-in-worldlines-sdks) |
| "Approve payment" endpoint                                               | named, not published                                                                           | not served                             | [Approval Has No Endpoint](payments.md#approval-has-no-endpoint) |
| native status of a partly captured payment                               | none published                                                                                 | `PARTIALLY_CAPTURED` label             | [Status Mapping](statuses.md#status-mapping) |
| no maintenance response example on any page or in the schema             | capture and cancel bodies reassembled from field `example:` values                             | inference                              | [maintenance-operations.md](maintenance-operations.md) |
| an address no route answers                                              | an empty body (published example) / "JSON for all of our payloads" (schema). No status published | `404` `errorResponse`, no `errors.id` or `errorCode` | [Simulator Decisions](errors.md#simulator-decisions) |
| `405` absent from the published status list                              | the same page instructs a caller to handle statuses outside it                                  | `405` `errorResponse`                  | [Simulator Decisions](errors.md#simulator-decisions) |
| temporary tokens                                                         | which requests mint a temporary token rather than a permanent one is unpublished               | every token permanent                  | [Get Hosted Tokenization](hosted-tokenization.md#get-hosted-tokenization) |
| hosted-tokenization read before a payer finishes                         | both members optional, no example                                                              | `200 {}`                               | [Get Hosted Tokenization](hosted-tokenization.md#get-hosted-tokenization) |

## No Worldline Read Route

`GET /payments/{paymentId}` and `GET /payments/{paymentId}/details` are not served, so a client that captures and
receives a new `payment.id` has no Worldline route to read it back. Testers use `GET
/__simulator/worldline/state/{anyIdentifier}` and the Payments screen, which link every id of a payment.

## Compatibility Checks

[Checks](../../core/compatibility-checks.md) (`WorldlineCompatibilityChecks`): a hold, a capture minting a new
`payment.id`, a refused signature, an unknown payment, an idempotent replay and the audit trail. The setup creates a
payment-method fixture. No check compares a fixture or scenario answer with a sample.

## Sources

All fetched on 2026-09-12. Section names are Worldline's.

| Page                              | URL (under `https://docs.direct.worldline-solutions.com/en/integration/`)                  | Sections used                                                                                                                                                                                 |
|-----------------------------------|---------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Developer guide                   | `api-developer-guide`                                                                        |                                                                                                                                                                                               |
| API environment and versioning    | `api-developer-guide/api`                                                                    | "Environments and endpoints", "API versioning"                                                                                                                                                |
| Authentication                    | `api-developer-guide/authentication`                                                         |                                                                                                                                                                                               |
| Manual authentication             | `api-developer-guide/manual-authentication`                                                  | "Implementation", "Collect key request information", "Prepare date headers", "Prepare canonical headers", "Build signature subject (create string-to-hash)", "Build authorisation header", "Troubleshooting mismatches" |
| Idempotent requests               | `api-developer-guide/idempotent-requests`                                                    | "Implement Idempotent Requests", "Possible outcomes of idempotent requests", "Response headers for subsequent requests", "Supported Methods"                                                  |
| Statuses                          | `api-developer-guide/statuses`                                                               | "Possible outcomes", "Numeric status codes"                                                                                                                                                   |
| Maintenance operations            | `api-developer-guide/maintenance-operations`                                                 | "Capture payments", "Cancel payments", "Refund payments", "Operation limits"                                                                                                                  |
| Authorisation and direct sale     | `api-developer-guide/authorisation-and-directsale`                                           | "Authorisation mode", "Process requests"                                                                                                                                                      |
| Transaction feedback              | `api-developer-guide/transaction-feedback`                                                   | "Decision matrix"                                                                                                                                                                             |
| Webhooks                          | `api-developer-guide/webhooks`                                                               | "Best practices", "Configuration", "Messages", "Status Changes", "Response", "Failure Recovery", "Testing"                                                                                    |
| API troubleshooting               | `api-developer-guide/api-troubleshooting`                                                    | "HTTP response codes", "Error Notifications", "Fix errors.id"                                                                                                                                 |
| Hosted Tokenization Page          | `basic-integration-methods/hosted-tokenization-page`                                         |                                                                                                                                                                                               |
| Hosted Checkout Page              | `basic-integration-methods/hosted-checkout-page`                                             |                                                                                                                                                                                               |
| Server-to-server                  | `basic-integration-methods/server-to-server`                                                 |                                                                                                                                                                                               |
| Java SDK                          | `how-to-integrate/server-sdks/java`                                                          |                                                                                                                                                                                               |

Also:

- Google Pay, https://docs.direct.worldline-solutions.com/en/payment-methods-and-features/payment-methods/google-pay
- the machine-readable contract, https://payment.preprod.direct.worldline-solutions.com/v1/public-contract-definition.yaml
  (OpenAPI 3.0.0, `info.title` "API specifications", `info.version` `2.506.0`)
- for Connect only, https://docs.connect.worldline-solutions.com/documentation/webhooks/

`https://developer.payments.worldline.com/` does not resolve. `worldline-prod-{1,2}.dotcms.cloud` serve the same pages
as CMS origins. The documentation host's canonical tags point at `docs.direct.worldline-solutions.com`.

Out of scope although published: payouts, mandates, payment links, hosted fields, batches, DCC, surcharging,
detokenization, standalone 3-D Secure.
