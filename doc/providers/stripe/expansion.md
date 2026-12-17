# Stripe Expansion

## Expansion Rules

| Rule | Contract | Evidence |
|---|---|---|
| Request scope | `expand` affects only that response; available on list/create/update/read endpoints with expandable fields | rule [expand-api], [expand] |
| Parameter location | GET query, POST body; other location ignored; no DELETE expansion; ephemeral key has no expandable field | rule [spec-2026-10-28.endive]; decision (unread location) |
| Paths | Dot-separated nesting, at most four properties, `data` included; `data` enters a list at any level | rule [expand], [expand-api] |
| No expansion | Absent/empty `expand=` returns ids and omits includables; an unset relation stays `null` | rule [expand], [spec-2026-10-28.endive] |
| Validation | Before endpoint execution/object lookup; merge shared prefixes; a refusal has no effects | decision |
| Property vocabulary | Judge against `2026-10-28.endive` at every answered version; `payment_record` and `paypay` accepted although absent at `2026-07-29.dahlia` / `2026-08-26.dahlia`; `sequra` accepted although absent at `2026-07-29.dahlia` | decision; [spec-2026-07-29.dahlia], [spec-2026-08-26.dahlia] |
| Published non-expandable property | Accept and stop judging trailing segments: e.g. `amount`, `metadata`, `review`, `card`, `customer.test_clock`; omitted properties stay absent, including Refund `customer`/`payment_method`, Charge `balance_transaction` | decision from [probe R-ignored][r-ignored]; no recorded secret-key equivalent |
| Lists | Accept `object`, `has_more`, `url` as no-ops; other paths pass through `data` | decision; [reported errors](errors.md#parameter-and-expansion-errors) |
| Scoping | Expand only same-account/run objects/refunds. Missing, foreign or removed-fixture targets stay ids; never invent an object or unset an existing reference | decision |
| Deleted customer | [Deleted Customer object](payment-lifecycle.md#customers); no includables | rule [spec-2026-10-28.endive] |
| Repeated relation | Read a shared target once per response | decision: one response describes one moment; lists have no paging bound |
| Errors | Expand successful answers only; embedded error intents are not expanded | decision: recordings do not settle it; [decline method rendering](errors.md#required-error-shape) is independent of `expand` |
| Client/control views | [Publishable reduction](client-keys.md#publishable-key); control origination/actions do not read `expand` | decision |
| Replay | [Idempotency](request-handling.md#idempotency) stores the expanded answer | rule |

## Expandable Relations

Schema evidence: relations are `anyOf` id/object; Customer also admits deleted shape; expandable fields are in
`x-expandableFields`. Includables need `expand` even when absent from that list, as `invoice_credit_balance` is
(**rule**, [spec-2026-10-28.endive], [customer-object]).

| Object | Relation/includable | Answer | Evidence |
|---|---|---|---|
| PaymentIntent | `customer`, `payment_method`, `latest_charge` | [Customer](payment-lifecycle.md#customers), [PaymentMethod](payment-methods.md#paymentmethods), [Charge](payment-lifecycle.md#charges) | rule [pi-object] |
| SetupIntent | `customer`, `payment_method` | [Customer](payment-lifecycle.md#customers), [PaymentMethod](payment-methods.md#paymentmethods) | rule [si-object] |
| PaymentMethod | `customer` | [Customer](payment-lifecycle.md#customers); lists use `data.customer` | rule [method-object] |
| Charge | `customer`, `payment_intent` | Its PI's Customer, including deleted shape; [PI](payment-lifecycle.md#paymentintents) | rule [charge-object] |
| Charge | included `refunds` | Nullable RefundList shape; all refunds newest first, `has_more=false`, `url=/v1/charges/{id}/refunds`; `refunds.data.` enters items | rule [charge-object], [spec-2026-10-28.endive]; decision (no paging route) |
| Refund | `charge`, `payment_intent` | [Charge](payment-lifecycle.md#charges), [PI](payment-lifecycle.md#paymentintents) | rule [refund-object] |
| Customer | included `sources`, `subscriptions`, `tax_ids` | Empty `object=list`, `data=[]`, `has_more=false`, `url=/v1/customers/{id}/{property}` | rule [customer-object]; decision (no items modelled) |
| Customer | included `cash_balance`, `invoice_credit_balance` | `null`, `{}` respectively | rule (nullable cash; map of balances) [customer-object]; decision (empty model) |
| Customer | included `tax` | `automatic_tax=unrecognized_location`, `ip_address=null`, `location=null`, `provider=stripe` | rule (provider default) [customer-object]; decision (no address/IP) |
| List | `data` | Apply subsequent path to each listed PaymentMethod | rule [expand] |

Auto-expansion ended for Customer sources/subscriptions/tax ids at `2020-08-27` and Charge refunds at `2022-11-15`
(**rule**, [changelog], [charge-auto-expand]); none of the answered versions auto-expands them.

[changelog]: https://docs.stripe.com/changelog.md
[charge-auto-expand]: https://docs.stripe.com/changelog/2022-11-15/deprecates-charges-auto-expand.md
[charge-object]: https://docs.stripe.com/api/charges/object.md
[customer-object]: https://docs.stripe.com/api/customers/object.md
[expand]: https://docs.stripe.com/expand.md
[expand-api]: https://docs.stripe.com/api/expanding_objects.md
[method-object]: https://docs.stripe.com/api/payment_methods/object.md
[pi-object]: https://docs.stripe.com/api/payment_intents/object
[r-ignored]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/StripeAPIBridgeNetworkTests/testRetrievePaymentIntent/0001_get_v1_payment_intents_pi_3RVwmeFY0qyl6XeW1AaJQfeN.tail
[refund-object]: https://docs.stripe.com/api/refunds/object
[si-object]: https://docs.stripe.com/api/setup_intents/object
[spec-2026-07-29.dahlia]: https://raw.githubusercontent.com/stripe/openapi/19be337d65af244fed355eaeb144de6dbeea82f1/latest/openapi.spec3.json
[spec-2026-08-26.dahlia]: https://raw.githubusercontent.com/stripe/openapi/9ac29c7795ab21c7711b4bc25bb2dd739552a5fa/latest/openapi.spec3.json
[spec-2026-10-28.endive]: https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json
