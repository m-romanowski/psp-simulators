# Stripe Simulator Contract

Stripe `/v1` as served by this simulator. Shared terms: [evidence classes](../../core/README.md#evidence-classes) and
[normalized states](../../core/README.md#common-normalized-state-vocabulary).

## Files

| Find | File |
|---|---|
| HTTP save-then-charge, manual capture, reconciliation | [Generic Flow](generic-flow.md) |
| Routes and secret, publishable or ephemeral access | [Routes](#routes) |
| Credentials, HTTP, CORS, account settings | [Authentication and Transport](#authentication-and-transport) |
| Validation order, form grammar, stored values, withholding, retry and replay, rows stored by older builds | [Request Handling](request-handling.md) |
| Server releases, mobile pins, breaking changes, schema conformance | [API Versions](api-versions.md) |
| Client secrets, reduced responses, ephemeral keys | [Client Keys](client-keys.md) |
| Relations and includables | [Expansion](expansion.md) |
| Dynamic or explicit selection, redirect and `return_url` requirement, card input, tokens, inline methods, test-id copies, PaymentMethod objects | [Payment Methods](payment-methods.md) |
| Outcome control, Customers, intents, capture, charges, refunds, status mapping | [Payment Lifecycle](payment-lifecycle.md) |
| Signing, delivery and events | [Webhooks](webhooks.md) |
| Error envelope and every refusal | [Errors](errors.md) |
| Test cards and personas | [Test Data](test-data.md) |
| Unsupported behaviour and evidence limits | [What Still Cannot Be Trusted Here](#what-still-cannot-be-trusted-here) |
| Compatibility checks and their gaps | [Compatibility Checks](#compatibility-checks) |
| Evidence classes, recordings, OpenAPI snapshots | [Sources](sources.md) |

## Clients

| Client | Evidence |
|---|---|
| Raw form/query HTTP | example: [Generic Flow](generic-flow.md) |
| `stripe-java 33.4.2`, `2026-08-26.dahlia` | example: [Java form encoding][java-form] and [mobile-key version requirement](https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/service/EphemeralKeyService.java) |
| Stripe's iOS client traffic at `2020-08-27` | probe: [recordings][recordings], [sample coverage](sources.md) |

## Routes

Access is scoped to the key's account and the resolved test run (**decision**). Ephemeral access is also scoped to its
customer. Authentication/refusal details: [transport](#authentication-and-transport), [client secrets](client-keys.md#publishable-key),
[errors](errors.md#authentication-and-version-errors). Scenario column: **decision**.

| Route | Secret | Publishable | Ephemeral | Scenario | Details |
|---|---|---|---|---|---|
| `POST /v1/customers` | yes | no | no | no | [Customers](payment-lifecycle.md#customers) |
| `GET /v1/customers/{id}` | yes | no | own customer | no | [Customers](payment-lifecycle.md#customers) |
| `POST /v1/customers/{id}` | yes | no | no | no | [Customers](payment-lifecycle.md#customers) |
| `DELETE /v1/customers/{id}` | yes | no | no | no | [Customers](payment-lifecycle.md#customers) |
| `POST /v1/ephemeral_keys` | yes | no | no | no | [Ephemeral Keys](client-keys.md#ephemeral-keys) |
| `POST /v1/setup_intents` | yes | no | no | no | [SetupIntents](payment-lifecycle.md#setupintents) |
| `GET /v1/setup_intents/{id}` | yes | with `client_secret` | no | no | [SetupIntents](payment-lifecycle.md#setupintents) |
| `POST /v1/setup_intents/{id}/confirm` | yes | with `client_secret` | no | yes | [SetupIntents](payment-lifecycle.md#setupintents) |
| `POST /v1/payment_intents` | yes | no | no | yes | [PaymentIntents](payment-lifecycle.md#paymentintents) |
| `GET /v1/payment_intents/{id}` | yes | with `client_secret` | no | no | [PaymentIntents](payment-lifecycle.md#paymentintents) |
| `POST /v1/payment_intents/{id}/confirm` | yes | with `client_secret` | no | yes | [PaymentIntents](payment-lifecycle.md#paymentintents) |
| `POST /v1/payment_intents/{id}/capture` | yes | no | no | yes | [PaymentIntents](payment-lifecycle.md#paymentintents) |
| `POST /v1/payment_intents/{id}/cancel` | yes | no | no | yes | [PaymentIntents](payment-lifecycle.md#paymentintents) |
| `GET /v1/charges/{id}` | yes | no | no | no | [Charges](payment-lifecycle.md#charges) |
| `POST /v1/refunds` | yes | no | no | yes | [Refunds](payment-lifecycle.md#refunds) |
| `POST /v1/payment_methods` | yes | yes, no secret | no | no | [Creation](payment-methods.md#paymentmethod-creation) |
| `GET /v1/payment_methods` | yes | no | no | no | [PaymentMethods](payment-methods.md#paymentmethods) |
| `GET /v1/customers/{id}/payment_methods` | yes | no | own customer | no | [PaymentMethods](payment-methods.md#paymentmethods) |
| `GET /v1/payment_methods/{id}` | yes | no | no | no | [PaymentMethods](payment-methods.md#paymentmethods) |
| `POST /v1/payment_methods/{id}/detach` | yes | no | no | no | [PaymentMethods](payment-methods.md#paymentmethods) |

Any other method or address under `/v1/customers`, `/v1/ephemeral_keys`, `/v1/setup_intents`, `/v1/payment_intents`,
`/v1/charges`, `/v1/refunds` or `/v1/payment_methods` answers [`404`](errors.md#authentication-and-version-errors)
(Unknown address/method, `StripeWireFaults`). Other `/v1` addresses are
[contested](../../design-constraints/unanswered-requests.md#nested-and-contested-namespaces).

## Authentication and Transport

| Item | Contract | Evidence |
|---|---|---|
| Base | Stripe: `https://api.stripe.com/v1/...`. Simulator base configurable | example [auth], decision |
| Authentication | Basic username is the API key, password unnecessary. Bearer also accepted unconditionally | rule [auth], decision |
| Key families | `sk_test_`, `pk_test_` as configured. Restricted `rk_test_` and all live-mode prefixes unsupported | rule (prefixes) [keys], decision (support) |
| TLS | Stripe rejects plain HTTP, simulator does not enforce TLS | rule [auth], decision |
| Body/query | POST reads only `application/x-www-form-urlencoded`. Other body types, including JSON, supply no fields. GET reads its query. Responses are JSON | example [auth], [java-form], decision |
| `Request-Id` | Every API answer. `req_sim_` + 24 hex characters. Stripe publishes the header name and an error request id beginning `req` | rule [errors](https://docs.stripe.com/api/errors), decision (shape) |
| CORS on Stripe routes | `Access-Control-Allow-Origin: *`. `Access-Control-Allow-Credentials: true`. Methods `GET, HEAD, PUT, PATCH, POST, DELETE`. Expose `Request-Id, Stripe-Manage-Version, Stripe-Should-Retry, X-Stripe-External-Auth-Required, X-Stripe-Privileged-Session-Required`. Max age `300`. `Vary: Origin`, with or without `Origin` | probe [recordings]: 3744/3745 responses, including errors |
| Preflight | OPTIONS with `Origin` and `Access-Control-Request-Method`: `200`, same CORS headers, requested `Access-Control-Allow-Headers`. No endpoint execution | decision: Authorization-bearing browser requests need it, no recorded preflight |
| CORS scope | Stripe addresses after alias resolution only. Absent from other providers, UI, control API and trail | decision |

### Account Settings

| Field | Constraint/default | Evidence |
|---|---|---|
| `secretKey` | Required `sk_test_`, at most 255 code points. The only value a request carries its account on | rule (prefix) [keys], decision (bound) |
| `publishableKey` | Optional `pk_test_`, at most 255. Blank means none. Disclosed without redaction | rule (public key/prefix) [keys], decision (bound/blank) |
| Key uniqueness | An account's credentials are unique within a run, different runs may reuse them. An unconfigured run cannot use the key | decision |
| `captureWindow` | Required ISO-8601 duration, from one microsecond (stored deadline precision) to 365 days (simulator bound). No default: Stripe names seven days as a default but publishes no fixed window, so the simulator adopts none | decision, [capture expiry](payment-lifecycle.md#paymentintents) |
| `refundStatus` | `PENDING`, `REQUIRES_ACTION`, `SUCCEEDED`, `FAILED` or `CANCELED`, upper case. Each gives the matching lower-case [refund status](payment-lifecycle.md#refunds). Default `SUCCEEDED` | decision |
| `apiVersion` | One answered release. Mobile pins refused. [Default and resolution](api-versions.md#answered-versions) | rule/decision there |
| `webhookSecret` | Optional `whsec_` signing secret, at most 255 code points. Absent means no `Stripe-Signature`. [Signing](webhooks.md#transport-and-signing) | rule [webhooks](https://docs.stripe.com/webhooks), decision (bound) |
| `webhookSignature` | `VALID` (default) or `CORRUPTED`, refused without `webhookSecret`. [Controls](webhooks.md#transport-and-signing) | decision |
| `webhookTimestampAge` | ISO-8601 duration from `PT0S` (default) to 365 days. Negative refused. Refused without `webhookSecret`. [Controls](webhooks.md#transport-and-signing) | decision |
| `settings.webhook.retryPlan` (run setting) | Not declared: setting it is `422`. Deliveries follow `simulator.webhook.retry-delays` ([provider settings](../../core/configuration.md#provider-settings)) | decision |

`secretKey` and `webhookSecret` are [secret fields](../../core/configuration.md#account-keys)
(`StripeAccount.ACCOUNT_FIELDS`).

Requests resolve the run from configured credentials. An application needs no simulator header (**decision**).

## What Still Cannot Be Trusted Here

| Surface | Boundary | Evidence |
|---|---|---|
| Intent responses | Omit `confirmation_method`, `next_action`, `shipping`, `description`, `canceled_at`, `processing`, `setup_future_usage`, legacy `source` and other fields beyond the [rendered subsets](payment-lifecycle.md). [Response conformance](api-versions.md#response-conformance) defines schema bounds | decision, probe [recordings], rule [openapi] |
| Refund responses | Omit `next_action`, `pending_reason`, `failure_reason`. No action payload modeled. Pinned schemas make `next_action` optional/non-nullable, current prose nullable. Omission satisfies both | decision, rule [refund-object], [openapi] |
| Unread parameters | Accepted without effect on every route/version. Stripe returns 400 / `invalid_request_error` / `parameter_unknown`, `param={name}`, “Received unknown parameter: {name}”. Public schemas omit real inputs such as `payment_method_data[card]`, so schema-only rejection would reject real integrations | decision, probe [r-unknown-param], [r-inline-missing] |
| Collection clients | No `/v1/elements/sessions`, Checkout Sessions API, Tokens API, complete Stripe.js/PaymentSheet, live collection or non-card rails. PaymentSheet's first `/v1/elements/sessions` call is absent from the published OpenAPI paths. SDK host override uses non-public mobile members and is unavailable on web | decision, rule [openapi], example [ios-sdk](https://github.com/stripe/stripe-ios), [android-sdk](https://github.com/stripe/stripe-android) |
| Authentication | No 3DS, challenge or `next_action` completion | decision, rule [testing](https://docs.stripe.com/testing.md) |
| Events | No `payment_intent.requires_action`, `setup_intent.succeeded`, `setup_intent.setup_failed`, `payment_method.attached`, `payment_method.detached` | decision, rule [event-types] |
| Refund events | No `charge.refunded` (published payload is Charge, real accounts also get it beside `refund.created`, including for partial refunds), `refund.updated`, `charge.refund.updated` or `refund.failed`. Latter updates concern selected methods or status changes, while [refund status](payment-lifecycle.md#refunds) is fixed here | decision, rule [event-types], [refund-object] |
| Selection dimensions | Beyond [modelled compatibility](payment-methods.md#payment-method-selection), Stripe also weighs amount, country, customer and Dashboard settings | rule [selection-change](https://docs.stripe.com/changelog/2023-08-16/automatic-payment-methods.md), decision |
| After-effect faults | Capture/refund transport failures are simulator fault controls. [Authoritative reads](payment-lifecycle.md#status-mapping) define reconciliation | decision, rule [low-level](https://docs.stripe.com/error-low-level) |

## Compatibility Checks

[Checks](../../core/compatibility-checks.md) (`StripeCompatibilityChecks`): a hold, a decline, an idempotent replay,
the webhook signature, an authentication refusal, scenario and fixture creation, and the audit trail. None covers
webhook retries.

[auth]: https://docs.stripe.com/api/authentication
[event-types]: https://docs.stripe.com/api/events/types
[java-form]: https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/net/FormEncoder.java
[keys]: https://docs.stripe.com/keys.md
[openapi]: https://github.com/stripe/openapi
[r-inline-missing]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[r-unknown-param]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentMethodModernTest/testCreateCardPaymentMethodWithAdditionalAPIStuff/0000_post_v1_payment_methods.tail
[recordings]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic
[refund-object]: https://docs.stripe.com/api/refunds/object
