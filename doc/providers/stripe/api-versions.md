# Stripe API Versions

## Answered Versions

| Choice/rule | Contract | Evidence |
|---|---|---|
| Published format | Dates `2011-06-21`…`2024-06-20`. From `2024-09-30.acacia`, `date.codename`. Dated `.preview` releases also exist | rule [changelog] |
| Release compatibility | Breaking changes in a major's first release, monthly releases are additive | rule [api-versions](https://docs.stripe.com/api-versions.md) |
| Supported server versions | Every regular basil, clover, dahlia and endive release, `2025-03-31.basil`…`2026-10-28.endive` | inference: basil capture/cancel semantics, [changes below](#version-changes) |
| SDK version headers | iOS pins `2020-08-27`, Android `2020-03-02`. Both send `Stripe-Version`, including iOS Customer reads | example [ios-sdk], [android-sdk], probe [recordings] |
| Mobile pins | `2020-03-02`, `2020-08-27` additionally accepted on publishable/ephemeral routes and secret-key `POST /v1/ephemeral_keys`. No other pre-basil version accepted | decision, example [ios-sdk], [android-sdk], [java-ephemeral](https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/service/EphemeralKeyService.java), probe [recordings] |
| Resolution | First non-blank `Stripe-Version` header, case-insensitive name, trimmed value, otherwise account `apiVersion` | rule [versioning](https://docs.stripe.com/api/versioning.md), decision (reading) |
| Account default | Empty setting gets fixed `2026-10-28.endive`. Stored defaults do not move with the release catalogue. [Older rows](request-handling.md#rows-stored-by-older-builds) | decision |
| Stored default shape | `date.codename`, excluding `.preview` | decision |
| Response header | `Stripe-Version` names the answered version, including form refusals. Absent on `401`, version refusal and forbidden publishable route | probe [recordings]: 3734/3745 responses, decision (refusal boundaries) |
| Beta suffix | Real traffic echoes `2020-08-27, vipps_preview=v1`. Simulator serves no beta | probe [recordings], decision |
| Unsupported/future/invalid values | [Version errors](errors.md#authentication-and-version-errors). Values compared exactly | decision, reported invalid-version text [invalid-version-report](https://wordpress.org/support/topic/invalid-stripe-api-version-yith_wcstripe_api_version/) |
| Event version | Endpoint version if set, otherwise account default in Stripe. Simulator has no endpoint objects and fixes `api_version` to the account default when scheduling, including a pending outcome scheduled before its event's `created` | rule [webhook-versioning], decision (scheduling) |
| Event retries | Same event body/version on every attempt | rule [webhook-versioning], decision (snapshot timing) |

## Version Changes

| Change | Release | Operations | Behaviour | Evidence |
|---|---|---|---|---|
| Writable `payment_method_types` removed | `2026-09-30.endive` | PI create/confirm, SI create. Stripe also removes it from update | Older requests retain the written selection. Endive uses the read-only computed object field and [refuses writes](errors.md#selection-errors) | rule [endive-selection](https://docs.stripe.com/changelog/endive/2026-09-30/removes-the-payment-method-types-parameter-from-payment-intents-and-setup-intents.md), [spec-2026-08-26.dahlia](https://raw.githubusercontent.com/stripe/openapi/9ac29c7795ab21c7711b4bc25bb2dd739552a5fa/latest/openapi.spec3.json), also published at unsupported `2026-08-26.preview` [preview-selection](https://docs.stripe.com/changelog/dahlia/2026-08-26/removes-payment-method-types-parameter-from-payment-intents-setup-intents) |
| Expiry reason | `2025-03-31.basil` | PI create/confirm/capture/cancel/retrieve, Charge retrieve, Refund create. Embedded/expanded/error/event PI objects included | `expired` at basil and newer, `automatic` at mobile pins. Requests unchanged | rule [basil-capture](https://docs.stripe.com/changelog/basil/2025-03-31/remove-refund-from-partial-capture-and-payment-cancellation-flow.md) |
| Change declaration | Each answered breaking release | At least one declared operation | Release, changelog URL, operations and request/response transformations | rule [version-design], decision (release/operation bounds) |
| Core transformation | All declared changes | Declared operations only | Current supported release at core. Request changes oldest first, response changes newest first. Request's own release excluded. Mobile pins take every declared change. Transform before replay storage | rule [version-design], decision (order and declaration bounds) |
| Additions | All answered versions | Responses, requests, enums, nested references and event/error objects | [Additive schema rules](#response-conformance) apply across versions | rule [version-design], probe [r-link], [r-apple] |

| Mobile-response evidence | Consequence | Evidence |
|---|---|---|
| `automatic_async` in 179 `2020-08-27` responses | Answer unchanged at the mobile pins | probe [recordings] |
| `2022-11-15` decline-code additions | None of the added values is emitted here | rule [decline-pi](https://docs.stripe.com/changelog/2022-11-15/adds-decline-codes-paymentintent-paymentmethod.md), [decline-si](https://docs.stripe.com/changelog/2022-11-15/adds-decline-codes-setupintent.md) |
| `charges` removed at `2022-11-15` | No recorded publishable response carries it | probe [recordings] |
| `2023-08-16` / `2024-04-10` defaults | Affect server creation, not a publishable operation | rule [selection-change](https://docs.stripe.com/changelog/2023-08-16/automatic-payment-methods.md), [async-default](https://docs.stripe.com/changelog/2024-04-10/automatic-sync-default-paymentintents.md) |
| `2020-03-02`…`2020-08-27` | No intervening breaking change affects an intent, Customer or PaymentMethod | rule [changelog] |

## Response Conformance

| Schema rule/boundary | Evidence |
|---|---|
| Emitted fields follow their answered-version JSON type, nullability, enum, expandable targets and list items | rule [spec-2026-10-28.endive] |
| An additive field uses its earliest published definition, including nested/transitive references. Additive enum values are allowed, declared breaking values are not backfilled | rule [version-design], probe [r-link], [r-apple] |
| `x-stripeBypassValidation` bypasses ordinary enum membership only, not declared breaking values. Unknown fields/values are invalid | rule [spec-2026-10-28.endive], decision |
| Field removal or narrowing of type/reference/union, nullability or enum requires a declared breaking change. Deliberately omitted fields/unrelated schemas are outside the emitted surface | decision, [breaking-change manifest](../../../src/test/resources/stripe-openapi/breaking-changes.json) |
| Rendered response roots, lists and referenced objects | decision, [omission manifest](../../../src/test/resources/stripe-openapi/omissions.json), [omissions](README.md#what-still-cannot-be-trusted-here) |
| A complete recorded `2020-08-27` PaymentMethod fits the schema. Legacy PI `source` is absent from every pinned public schema. [Rendered omissions](README.md#what-still-cannot-be-trusted-here) | probe [r-method], decision |
| Ephemeral-key [customer association](client-keys.md#ephemeral-keys) is a published example absent from OpenAPI, applied at every answered version | example [ephemeral-object](https://docs.stripe.com/api/ephemeral_keys/object), decision, [example extension](../../../src/test/resources/stripe-openapi/evidence-overrides.json) |
| Immutable per-release response snapshots retain references, types, nullability, enums, properties, unions/intersections, items, additional properties and Stripe extensions. No requests/descriptions/unrelated schemas | decision, [snapshot sources](sources.md) |

[android-sdk]: https://github.com/stripe/stripe-android
[changelog]: https://docs.stripe.com/changelog.md
[ios-sdk]: https://github.com/stripe/stripe-ios
[r-apple]: ../../../src/test/resources/stripe-ios-recorded-traffic/CheckoutApplePayContextFunctionalTest/testCompletesPayment/0005_get_v1_payment_intents_pi_3UVe60Lu5o3P18Zp1ny1phsB.tail
[r-link]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetLPMConfirmFlowTests/testLinkCardConfirmFlows/0002_get_v1_payment_intents_pi_3UVdlcGoesj9fw9Q1dp9Xowy.tail
[r-method]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentMethodFunctionalTest/testCreateCardPaymentMethod/0000_post_v1_payment_methods.tail
[recordings]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic
[spec-2026-10-28.endive]: https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json
[version-design]: https://stripe.com/blog/api-versioning
[webhook-versioning]: https://docs.stripe.com/webhooks/versioning.md
