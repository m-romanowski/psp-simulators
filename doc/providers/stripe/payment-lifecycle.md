# Stripe Payment Lifecycle

Common access, identifiers, parameter parsing and retention: [Routes](README.md#routes),
[transport](README.md#authentication-and-transport), [request handling](request-handling.md), [errors](errors.md).

## Where the Outcome Lives

| Outcome/control | Contract | Evidence |
|---|---|---|
| HTTP vocabulary | `200`, `400`, `401`, `402`, `403`, `404`, `409`, `424`, `429`, `500`, `502`, `503`, `504` | rule [errors] |
| Failed-payment category | Failed charge/declined card belongs to `4xx`; 402 means valid parameters but failed request | rule [errors] |
| Payment decline | `402` error and retrievable `requires_payment_method` intent; error lives on the operation | rule [save-reuse] |
| Nonterminal state | Read the body; `requires_action`, `processing` and post-failure `requires_payment_method` can be returned by reads as `200` | rule [lifecycle], [errors] |
| Scenarios | Per operation in [Routes](README.md#routes); saving and charging are independent decisions | decision |
| Instrument fallback | [Test Data](test-data.md#test-cards) | rule/decision there |
| Evidence boundary | Stripe publishes no complete status-per-code table; [error tables](errors.md#required-error-shape) classify each status | rule [errors]; inference |

## Customers

| Operation/property | Contract | Evidence |
|---|---|---|
| Object | `id`, `object=customer`, `created`, `email`, `livemode` | rule/example [customer-object]; decision (subset) |
| Create/update | Read only `email`; blank update leaves it unchanged | rule [customer-create], [customer-update]; decision (blank/unread fields) |
| Delete | Permanent; return `{"id": ..., "object": "customer", "deleted": true}`; Stripe also cancels subscriptions, which are unmodelled here | rule/example [customer-delete] |
| Deletion effect | Detach every saved method; deleted customer remains retrievable as the deleted object | rule [customer-delete]; decision (detach interpretation) |
| Deleted update / repeated delete | [Customer errors](errors.md#resource-and-method-errors) | rule (no further operations) [customer-delete]; decision (shape) |
| Fixture | `providerIds.customerId` seeds Customer under fixture `merchantId`; [identifier constraints](request-handling.md#resource-identifiers) | decision |
| Native/normalized status | `customer` → `SUCCEEDED`; `customer deleted=true` → `CANCELLED` | decision |

## SetupIntents

| Operation/property | Contract | Evidence |
|---|---|---|
| Create input | `customer`, `usage=on_session/off_session` (default `off_session`), `payment_method`, metadata, [selection](payment-methods.md#payment-method-selection), [inline data](payment-methods.md#inline-methods-and-test-id-copies) | rule [si-create], [si-object] |
| Initial state | With method: `requires_confirmation`; without: `requires_payment_method`; create accepts any otherwise-valid customer id without lookup | rule [lifecycle]; decision (customer lookup) |
| Retrieve | Current object or [resource error](errors.md#resource-and-method-errors) | rule [si-retrieve] |
| Confirm | Attach to the named customer and mark `succeeded` atomically; this is the only non-fixture attachment path | rule [si-confirm], [si-object]; decision (attachment surface) |
| Scenario presets | `CARD_ADD_SUCCESS`, `CARD_ADD_FAILED` | decision; [operation scope](README.md#routes) |
| Failed setup | `requires_payment_method`, previous failure in `last_setup_error`; no `failed` native status | rule [si-object] |
| Method/customer checks | [Resource and method errors](errors.md#resource-and-method-errors); method of another customer, detached method, deleted/missing customer and unsupported/unknown method are refused before writing | rule [si-object], [customer-delete]; probe [r-unknown-si]; inference (attached method with no customer) |
| Object | `id`, `object`, `allowed_payment_method_types`, `automatic_payment_methods`, `client_secret`, `created`, `customer`, `excluded_payment_method_types`, `last_setup_error`, `livemode`, `payment_method`, `payment_method_configuration_details`, `payment_method_types`, `status`, `usage` | rule [si-object]; decision (subset) |
| PayPal data | Payer fields remain null: setup neither authorizes nor settles | rule [method-object]; decision |
| UI creation | Create alone or create + server-side confirm; a wizard-confirmed PI/SI sends dynamic selection with `allow_redirects=never` | decision; rule (no-return-URL configuration) [selection-change] |
| States and events | [Status Mapping](#status-mapping), [Webhooks](webhooks.md) | rule/decision there |

## PaymentIntents

| Operation/property | Contract | Evidence |
|---|---|---|
| Create input | `amount`, `currency`, `capture_method`, `customer`, `receipt_email`, `payment_method`, metadata, selection, `confirm`, `off_session`, inline data | rule [pi-create]; [selection](payment-methods.md#payment-method-selection), [creation](payment-methods.md#paymentmethod-creation), [validation](errors.md#confirmation-errors) |
| Capture methods | `manual`, `automatic`, `automatic_async` (default); automatic forms behave alike | rule [pi-create], [async-default]; decision (same handling) |
| Off-session meaning | Customer is outside checkout and cannot authenticate during the attempt | rule [pi-create] |
| Create/confirm state | No method → `requires_payment_method`; method without confirm → `requires_confirmation`; successful confirm → `requires_capture` for manual, `succeeded` otherwise | rule [lifecycle], [pi-confirm] |
| Customer | Create stores any otherwise-valid id; attached method must match it, including on inline confirm | rule [pi-create], [pi-confirm], [spec-2026-10-28.endive]; decision (no customer lookup at create) |
| Pending | Scenario can put card payment in `processing` and settle after delay. Stripe publishes this state for asynchronous methods, e.g. bank debits. A `fault` on the rule answers the fault after the operation commits. A confirm, and a create with `confirm`, commit the payment in `processing`. A create without `confirm` commits it as without the rule, `requires_payment_method` or `requires_confirmation` | rule [lifecycle], decision (card scenario, fault after the operation) |
| Confirmation limit | Stripe has an unpublished variable upper bound, then cancels; simulator enforces no bound | rule [pi-confirm]; decision |
| Retrieve | Current state; [resource error](errors.md#resource-and-method-errors) for unknown id | rule [pi-retrieve] |
| Object | `id`, `object`, `allowed_payment_method_types`, `amount`, `amount_capturable`, `amount_received`, `automatic_payment_methods`, `cancellation_reason`, `capture_method`, `client_secret`, `created`, `currency`, `customer`, `excluded_payment_method_types`, `last_payment_error`, `latest_charge`, `livemode`, `payment_method`, `payment_method_configuration_details`, `payment_method_types`, `receipt_email`, `status` | rule [pi-object]; decision (subset) |
| `latest_charge` | Null until a confirmation attempt; [charge lifecycle](#charges) | rule [pi-object] |
| Additional authentication | [Omissions](README.md#what-still-cannot-be-trusted-here), [explicit authentication-required decline](errors.md#issuer-errors) | rule [pi-confirm]; decision |

| Capture/cancel | Contract | Evidence |
|---|---|---|
| Capture | Only `requires_capture`; `amount_to_capture` defaults to full capturable amount and cannot exceed it; returns PI or [capture error](errors.md#capture-and-refund-errors) | rule [pi-capture] |
| Final capture | `final_capture=true` default; release remaining authorization and end `succeeded` | rule [multicapture] |
| Non-final capture | `false` keeps remainder authorized; PI stays `requires_capture` until final/default-final capture or expiry | rule [multicapture] |
| Release without refund | Partial final capture and cancellation release uncaptured authorization without creating a Refund | rule [basil-capture] |
| Published partial example | 10 USD authorized, 7 USD non-final capture → `amount_received=700`, `amount_capturable=300` | example [multicapture] |
| Capture count | Up to 50 non-final captures, then one additional final capture | rule [multicapture] |
| Eligibility | Stripe: online card/manual capture, Amex, Visa, Discover, Mastercard, Cartes Bancaires, Diners Club, CUP, JCB and IC+ pricing; simulator permits every manual intent | rule [multicapture]; decision (no eligibility model) |
| Expiry | Stripe default seven days; simulator uses [configured window](README.md#account-settings). At deadline: `canceled`/`CANCELLED`, capturable remainder `0`, `capturesAccepted=false` | rule [pi-capture]; decision |
| Cancel states | `requires_payment_method`, `requires_capture`, `requires_confirmation`, `requires_action`; rare `processing` limited in Stripe to ACH/ACSS/AU BECS/BACS/NZ BECS/SEPA and varying windows; simulator also permits processing cards | rule [pi-cancel]; decision |
| Cancel effect | Release remaining `amount_capturable`; already-cancelled/non-cancellable intents refuse; no further charges or operations on the PI after cancellation | rule [pi-cancel]; [errors](errors.md#capture-and-refund-errors) |
| Cancel reason input | `duplicate`, `fraudulent`, `requested_by_customer`, `abandoned` | rule [pi-cancel] |
| Cancel reason output | Also published: `failed_invoice`, `void_invoice`, `automatic`, `expired`; generated internally. Simulator expiry follows [version transformation](api-versions.md#version-changes) | rule [pi-object], [basil-capture] |

## Refunds

| Operation/property | Contract | Evidence |
|---|---|---|
| Target | `payment_intent` or `charge`; both/neither [refuse](errors.md#capture-and-refund-errors). Stripe also supports out-of-scope `origin=customer_balance` in place of both | rule [refund-create]; decision (exclusive target) |
| Charge target | Same semantics as refunding that charge's PI; failed charge [refuses](errors.md#capture-and-refund-errors) | decision |
| Amount | Positive minor units, at most captured minus refunded; omit for full remainder | rule [refund-create]; inference (omission) |
| Repeated refunds | Partial refunds allowed until full amount; fully refunded/disputed/over-remainder cases [refuse](errors.md#capture-and-refund-errors) | rule [refund-create], [codes] |
| During authorization | Refund captured money while PI remains `requires_capture`; capturable amount unaffected | rule [multicapture]; decision (unchanged authorization) |
| Reason | Input `duplicate`, `fraudulent`, `requested_by_customer`; published object additionally allows `expired_uncaptured_charge` | rule [refund-create], [refund-object] |
| Object | `id`, `object=refund`, `amount`, `currency`, nullable/expandable `payment_intent` and `charge`, `reason`, `status`, `created` | rule/example [refund-object]; decision (subset) |
| Status enum | `pending`, `requires_action`, `succeeded`, `failed`, `canceled` | rule [refund-object] |
| Simulator status | Account's [refundStatus](README.md#account-settings), fixed after creation; pending/action holds money against further refunds, failed/canceled does not; refund qualifier counts settled success only | decision: no published rule for when `amount_refunded` moves |
| Published optional details | `next_action` describes required action; `pending_reason`: `processing`, `insufficient_funds`, `charge_pending`; `failure_reason`: `lost_or_stolen_card`, `expired_or_canceled_card`, `charge_for_pending_refund_disputed`, `insufficient_funds`, `declined`, `merchant_request`, `unknown` | rule [refund-object]; [omitted here](README.md#what-still-cannot-be-trusted-here) |

## Charges

| Property/effect | Contract | Evidence |
|---|---|---|
| Retrieve | Charge named by PI's latest-charge reference; [resource error](errors.md#resource-and-method-errors) if unknown | rule [charge-object]; decision |
| Object | `id`, `object`, `amount`, `amount_captured`, `amount_refunded`, `captured`, `currency`, `customer` (PI's), `outcome`, `paid`, `payment_intent`, `payment_method`, `refunded`, `status` | rule [charge-object]; decision (subset) |
| Minting | One charge per inline or separate confirmation attempt, success or decline; none on unconfirmed create, capture or cancel; latest attempt wins | decision |
| Status | Stripe enum `succeeded`, `pending`, `failed`; simulator fixes success/failure at mint and never reaches pending | rule [charge-object]; decision |
| `paid` | Succeeded, including an authorized uncaptured or released hold | rule [charge-object] |
| `captured` | Authorization closed and positive captured amount; a never-captured cancelled hold stays false | rule [charge-object], [multicapture]; decision (zero captured cancellation is unspecified) |
| `refunded` | Authorization closed, positive capture, settled refund sum equals captured sum; partial refund stays false | rule [charge-object], [multicapture]; decision |
| Amounts | Capture sum and settled refund sum; both zero on failed charge | decision |
| Decline outcome | [Issuer errors](errors.md#issuer-errors) | decision/probe there |
| Legacy references | PI confirmed without a stored charge retains `latest_charge=null`; latest recoverable old failed charge gets its intent's reason; unrecoverable older failures keep null | decision |
| Control/reset | Charge is not a control-read object and not counted by reset | decision |

## Status Mapping

Native enums and normalized state; **rule** for native vocabulary [lifecycle], [si-object], **decision** for mapping.

| PaymentIntent native state | Normalized | Emission/boundary |
|---|---|---|
| `requires_payment_method`, `requires_confirmation` | `NOT_INITIALIZED` | Failed attempt differs by `last_payment_error`; decline carried on operation |
| `requires_action` | `NOT_INITIALIZED` | Published but never reached here; common vocabulary has no awaiting-authentication state |
| Legacy `requires_source`, `requires_source_action` | `NOT_INITIALIZED` | Used before `2019-02-11`, never emitted here |
| `requires_capture` | `READY_FOR_CAPTURE` | Before captures |
| `requires_capture` with non-final captures and capturable remainder | `PARTIALLY_CAPTURED` | Derived from capture operations; while authorization is open wins over refund qualifier |
| `processing` | `PROCESSING` | [Scenario pending](#paymentintents) |
| `succeeded` | `SUCCEEDED` | Default-final partial capture forfeits remaining authorization |
| `canceled` | `CANCELLED` | Stripe also uses it after confirmation limit failure |
| Unrecognised | `UNKNOWN` | — |

Refund state derives from refund objects, not PI native status (**decision**):

| Refund | Payment qualifier | Refund normalized |
|---|---|---|
| `succeeded`, part of capture | `PARTIALLY_REFUNDED` | `SUCCEEDED` |
| `succeeded`, whole capture | `REFUNDED` | `SUCCEEDED` |
| `pending` / `requires_action` | Unchanged | `PROCESSING` |
| `failed` / `canceled` | Settled-refund qualifier | `FAILED` / `CANCELLED` |

| SetupIntent native state | Normalized | Emission |
|---|---|---|
| `requires_payment_method` before confirm, `requires_confirmation` | `NOT_INITIALIZED` | yes |
| `requires_action` | `NOT_INITIALIZED` | published, not reached |
| `processing` | `PROCESSING` | published, not reached |
| `succeeded` | `SUCCEEDED` | yes |
| `requires_payment_method` with `last_setup_error` | `FAILED` | yes |
| `canceled` | `CANCELLED` | published, not reached |
| Unrecognised | `UNKNOWN` | — |

After an after-effect fault, GET is authoritative. Conflicting webhook/GET while converging is unreconciled, not
`UNKNOWN` (**decision**); Stripe calls a `500` indeterminate (**rule**, [low-level]).

[async-default]: https://docs.stripe.com/changelog/2024-04-10/automatic-sync-default-paymentintents.md
[basil-capture]: https://docs.stripe.com/changelog/basil/2025-03-31/remove-refund-from-partial-capture-and-payment-cancellation-flow.md
[charge-object]: https://docs.stripe.com/api/charges/object.md
[codes]: https://docs.stripe.com/error-codes
[customer-create]: https://docs.stripe.com/api/customers/create
[customer-delete]: https://docs.stripe.com/api/customers/delete
[customer-object]: https://docs.stripe.com/api/customers/object.md
[customer-update]: https://docs.stripe.com/api/customers/update
[errors]: https://docs.stripe.com/api/errors
[lifecycle]: https://docs.stripe.com/payments/paymentintents/lifecycle
[low-level]: https://docs.stripe.com/error-low-level
[method-object]: https://docs.stripe.com/api/payment_methods/object.md
[multicapture]: https://docs.stripe.com/payments/multicapture
[pi-cancel]: https://docs.stripe.com/api/payment_intents/cancel
[pi-capture]: https://docs.stripe.com/api/payment_intents/capture
[pi-confirm]: https://docs.stripe.com/api/payment_intents/confirm.md
[pi-create]: https://docs.stripe.com/api/payment_intents/create
[pi-object]: https://docs.stripe.com/api/payment_intents/object
[pi-retrieve]: https://docs.stripe.com/api/payment_intents/retrieve.md
[r-unknown-si]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsavedpmsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[refund-create]: https://docs.stripe.com/api/refunds/create
[refund-object]: https://docs.stripe.com/api/refunds/object
[save-reuse]: https://docs.stripe.com/payments/save-and-reuse
[selection-change]: https://docs.stripe.com/changelog/2023-08-16/automatic-payment-methods.md
[si-confirm]: https://docs.stripe.com/api/setup_intents/confirm.md
[si-create]: https://docs.stripe.com/api/setup_intents/create
[si-object]: https://docs.stripe.com/api/setup_intents/object
[si-retrieve]: https://docs.stripe.com/api/setup_intents/retrieve.md
[spec-2026-10-28.endive]: https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json
