# Stripe Payment Methods

## Payment Method Selection

| Parameter | PI create | PI confirm | SI create | SI confirm | Evidence |
|---|---|---|---|---|---|
| `automatic_payment_methods` | yes | ignored | yes | ignored | rule [spec-2026-10-28.endive]; decision (unread parameters) |
| `allowed_payment_method_types` | yes | yes | yes | yes | rule: introduced `2026-07-29.dahlia` [allowed-selection]; additive across answered versions |
| `excluded_payment_method_types` | list | list or empty `""` | list | ignored | rule [spec-2026-07-29.dahlia], [spec-2026-10-28.endive] |
| `payment_method_configuration` | yes | ignored | yes | ignored | rule [pi-create], [si-create]; bound [stored values](request-handling.md#resource-identifiers) |
| `payment_method_types` | [version change](api-versions.md#version-changes) | [version change](api-versions.md#version-changes) | [version change](api-versions.md#version-changes) | ignored at every release: never published here | rule [spec-2026-07-29.dahlia], [spec-2026-08-26.dahlia] |

| Selection | Result | Evidence/reason |
|---|---|---|
| Modelled compatibility | `card`, `paypal`; Dashboard assumed to enable both. Cards support most currencies; PayPal: AUD, CAD, CHF, CZK, DKK, EUR, GBP, HKD, NOK, NZD, PLN, SEK, SGD, USD. Both support PI, SI and manual capture | rule [method-support], [paypal]; decision (model/Dashboard) |
| Compatibility filter | Currency and redirects only; SI has no currency. `allow_redirects=never` removes PayPal, not card | rule [selection-change], [method-support]; decision (no amount, country or customer filter) |
| Dynamic | No selector, `enabled=true`, exclusions or configuration: compatible modelled types, not excluded, ordered `card`, `paypal`; object has `automatic_payment_methods.enabled=true` | rule (default) [selection-change]; decision (order) |
| Dynamic redirect flag | Echo as sent; omit `allow_redirects` when absent, not `null` | rule [spec-2026-08-26.dahlia], [spec-2026-10-28.endive] |
| `enabled=false` alone | Offer `card` | rule [selection-change] (pre-dynamic default) |
| Allowed list | Silently filter incompatible/unmodelled types; preserve sent order, deduplicate; echo deduplicated allowed list | rule [allowed-selection]; decision (order/unmodelled types) |
| Explicit type list | String list with no schema enum; preserve order, deduplicate; incompatible, unmodelled or unpublished type [refuses](errors.md#selection-errors), rather than filtering | rule [allowed-selection], [spec-2026-08-26.dahlia]; probe (shape) [r-invalid-type] |
| Published enums | Allowed list: 99 values; exclusions: 55 values | rule [spec-2026-10-28.endive] |
| Configuration | Opaque id, at most 100 characters; no lookup; dynamic selection; details `{"id": sent, "parent": null}`, otherwise `null` | rule (bound) [spec-2026-10-28.endive]; decision: no configuration objects |
| Automatic hash | Required `enabled` boolean; `allow_redirects` enum `always`/`never` | rule [spec-2026-10-28.endive] |
| Object fields | `allowed_payment_method_types`, `automatic_payment_methods`, `excluded_payment_method_types`, `payment_method_configuration_details`, computed `payment_method_types` | rule [pi-object], [si-object] |
| Confirm replacement | Allowed/explicit list replaces selection; exclusions recompute dynamic selection; no selector preserves it; persist only with the confirm's state change | decision |
| Empty exclusions on PI confirm | Dynamic selection recomputed without exclusions, object shows `null`; otherwise keep selection, accept empty value | rule (empty form) [spec-2026-10-28.endive]; decision (effect) |
| Legacy stored selection | PI keeps `["card"]`, SI `["card", "paypal"]`; both read as dynamic | decision: preserve their answered lists |
| Dynamic confirmation | Requires `return_url` unless redirects are disabled; PI additionally accepts an off-session exemption; blank URL is absent | rule [selection-change]; [off-session values/errors](errors.md#confirmation-errors) |
| Type of a held method | Must be offered by the selected set; [incompatible-method errors](errors.md#selection-errors) | decision; published code descriptions [codes] |
| Unheld test method | No type check when no published card hash exists; [resolution boundary](#inline-methods-and-test-id-copies) | decision |

| Exclusive combination | Evidence/reason |
|---|---|
| Allowed list with explicit list, exclusions, automatic hash or configuration | rule [allowed-selection] |
| Explicit list with `enabled=true` | decision: fixed versus computed list; report [exclusive-report] |
| Exclusions/configuration with explicit list or `enabled=false` | decision: both need dynamic selection |
| Non-empty confirm exclusions on a non-dynamic selection | decision; error names the parameter that fixed selection |
| Explicit list with `enabled=false` | Accepted (decision) |

Errors: [Selection errors](errors.md#selection-errors). Confirmation validation order:
[Confirmation errors](errors.md#confirmation-errors).

## PaymentMethod Creation

Route access: [Routes](README.md#routes). Output: [PaymentMethods](#paymentmethods). Refusals: [card creation errors](errors.md#card-creation-errors).

| Parameter | Accepted input/default | Evidence |
|---|---|---|
| `type` | Required; simulator creates `card` only; PayPal is fixture-only | rule [method-create]; decision (modelled input) |
| `card` | Hash: required `number`, `exp_month`, `exp_year`, optional `cvc`; or `token` alone | rule [method-create], [spec-2026-10-28.endive] (`anyOf`) |
| Number | Remove spaces; 12–19 digits and valid Luhn | probe [r-method], [r-create-token], [r-token-invalid]; decision (length) |
| Expiry | Integer month 1–12; two-digit year nearest the run clock, at most 49 years ahead/50 behind; four-digit year literal; no past year/month | probe [r-year], [r-token-year]; rule [testing]; decision (window/month attribution) |
| `cvc` | Optional/blank means none; otherwise 3 or 4 digits regardless of brand | rule [testing]; decision (no brand-specific length) |
| `billing_details` | String values at most 5000; `address`, `email`, `name`, `phone` may be empty strings | rule [spec-2026-10-28.endive] |
| `metadata` | At most 50 keys, key length 40, value length 500 | rule [metadata] |
| `allow_redisplay` | `always`, `limited`, `unspecified`; default `unspecified` | rule [method-create] |
| `card[token]` | Published tokens from card-brand/country and [decline tables](test-data.md#test-cards); no Tokens API | decision; rule (test values) [testing] |
| Other parameters | `card[networks]`, `customer`, `payment_method` and unconsumed fields have no effect | decision; [unknown parameters](README.md#what-still-cannot-be-trusted-here) |
| Validation order | Token → required card fields → number → month/year integers → month → year → month against clock → CVC → billing → metadata → redisplay | decision: Stripe publishes no order |

### Card catalogue

| Input | Card facts | Evidence/reason |
|---|---|---|
| Published success cards | Brand/country tables in [Testing][testing], except BCcard, DinaCard, Carnet; exclude co-branded Cartes Bancaires/eftpos | rule; decision: no published single API brand for these rows |
| Issuer-decline cards | [Test Data](test-data.md#test-cards) | rule [testing] |
| `pm_card_jcb`, `tok_jcb` | Japan's `3530111333300000`, the country-bearing JCB row | decision |
| `pm_card_amex`, `pm_card_discover`, `pm_card_diners` | First number listed for that brand | decision |
| Uncatalogued number | Only infer facts the number itself supplies; no invented brand/country/funding | decision; [card attributes](#card-attributes) |

### Inline methods and test-id copies

| Input/effect | Contract | Evidence |
|---|---|---|
| `payment_method_data` | PI create with/without confirm, PI confirm, SI create/confirm; same body parser with prefixed paths; card-error `param` remains bare | rule [pi-create], [pi-confirm], [si-create], [si-confirm]; probe [r-inline-pi], [r-inline-si] |
| Conflicting `payment_method` | Nonblank value with inline data [refuses](errors.md#card-creation-errors) | decision: both select one method |
| Confirm parsing order | [Confirmation errors](errors.md#confirmation-errors); probe used an already-succeeded SI | probe [r-inline-missing] |
| Minting | Mint/store with intent change on success, decline or pending outcome; no method on validation refusal, lost race or preempt; create stores with its intent | probe [r-decline-pi], [r-decline-si]; decision (atomicity) |
| Attachment | Successful SI with customer attaches; PI leaves a newly created method unattached | rule [si-object], [pi-create] |
| Initial intent state | With inline data, same `requires_confirmation` as a named method | rule [lifecycle] |
| Published test id | Catalogued `pm_card_*` on any PI/SI create/confirm uses a fresh copy per use, with [generated id](request-handling.md#resource-identifiers) | probe [r-attached] |
| Copy fields | Published card hash and [copy expiry](#card-attributes), no customer/billing/metadata | probe [r-attached], [r-decline-pi]; decision (mint timing) |
| Held fixture | Wins over copying, even with a published test id; its own fields are used | decision: fixture declares the object |
| Unheld/uncatalogued id | Refused on confirms and PI inline confirm, except PI accepts `pm_card_`, `pm_usBankAccount_`, `pm_sepaDebit_` stems as unknown methods; non-confirming create stores the id as sent | probe (unknown PM) [r-unknown-pm]; rule (stems) [testing]; decision (permissive fallback) |
| Rule instrument identity | [Test Data](test-data.md#test-cards) | decision |

## PaymentMethods

Creation and copies: [PaymentMethod Creation](#paymentmethod-creation). Keys: [Routes](README.md#routes).

| Property/operation | Contract | Evidence |
|---|---|---|
| Object | `id`, `object=payment_method`, `allow_redisplay`, `billing_details`, `created`, `customer`, `livemode=false`, `metadata`, `type`, type-specific hash | rule [method-object]; decision (subset); [publishable allowlist](client-keys.md#publishable-key) |
| Billing object | `address` (`city`, `country`, `line1`, `line2`, `postal_code`, `state`), `email`, `name`, `phone`, `tax_id` | rule [method-object] |
| Unattached customer | `customer=null` | rule [method-object] |
| Account list | Optional `customer`/`type`; unknown filter gives empty list. Stripe excludes `custom` when no type is supplied | rule [method-list]; decision (unknown filter) |
| Customer list | Given customer only; unknown customer [refuses](errors.md#resource-and-method-errors) | rule [method-customer-list]; decision (error) |
| Lists | `object=list`, `url`, `data[]`, newest first, `has_more=false`, no paging/`limit` | example [method-list]; decision (ordering/paging) |
| Fixture types | `card` → `card`, `wallet` → `paypal`; `psp-token` refused | decision: no Tokens API |
| Fixture requirements | Required `providerIds.paymentMethodId`; [account/id constraints](request-handling.md#resource-identifiers) | decision |
| Fixture card facts | Own brand/last4/expiry/funding; empty billing/metadata; country/display brand/regulated status/3DS usage null; only network is its brand | decision |
| PayPal hash | `payer_email`, `payer_id`, `country`, all null and unsettable here; Stripe supplies payer email/country at authorization/settlement and publishes PayerID as its customer identifier | rule [method-object]; decision (no payer flow) |
| Detach | Return method with null customer; permanent: cannot pay or reattach; [repeat/never-attached errors](errors.md#resource-and-method-errors) | rule/example [method-detach]; decision (error) |
| Fixture removal/reset | Removing fixture removes method, keeps customer; run reset removes API-created methods | decision |
| Legacy creation fields | Stored PM without creation attributes retains brand as its sole network and empty metadata | decision |

### Card attributes

| Member | Created/copied card | Evidence |
|---|---|---|
| `brand` | Testing catalogue's Visa/Mastercard/Amex/Discover/Diners/JCB/UnionPay value; `unknown` if absent | rule [testing], [method-object] |
| `funding` | Listed debit/prepaid/credit; credit for the recorded Visa numbers below; unknown otherwise | rule [testing]; probe [r-method], [r-decline-pi], [r-checkout-decline] |
| `country` | Testing country row; US for the recorded Visa numbers; null otherwise | rule [testing]; probe [r-method], [r-decline-pi], [r-checkout-decline] |
| `display_brand` | `american_express`, `diners_club`, `union_pay`, otherwise brand; null for unknown | inference from published values [method-object] |
| `networks` | `{available: [brand], preferred: null}`; null for unknown | probe (Visa) [r-method]; inference (others) |
| `regulated_status`, `three_d_secure_usage` | `unregulated`, `{supported: true}` for recorded Visa; null otherwise | probe [r-method]; rule (nullable) [method-object] |
| `last4` | Last four digits | rule [method-object] |
| Expiry | Raw card: supplied month/year; copy/token: run month and following year | probe (copy) [r-attached]; decision (token) |
| `checks` | `address_line1_check`, `address_postal_code_check`, `cvc_check` all null | probe [r-method] |
| `generated_from`, `wallet` | Null | probe [r-method] |
| `fingerprint` | Absent | probe (publishable) [r-method]; decision (secret): no full number retained |

The recorded Visa facts apply to `4242424242424242`, `4000000000009995`, `4000000000000002` (**probe**,
[r-method], [r-new-decline], [r-checkout-decline]). Token/id `6/2026` for a June 2025 request and `2/2027` for February
2026 illustrate the copy expiry rule (**probe**, [r-attached], [r-copy-expiry]).

[allowed-selection]: https://docs.stripe.com/changelog/dahlia/2026-07-29/allowed-payment-method-types-parameter.md
[codes]: https://docs.stripe.com/error-codes
[exclusive-report]: https://github.com/laravel/cashier-stripe/pull/1345
[lifecycle]: https://docs.stripe.com/payments/paymentintents/lifecycle
[metadata]: https://docs.stripe.com/api/metadata.md
[method-create]: https://docs.stripe.com/api/payment_methods/create.md
[method-customer-list]: https://docs.stripe.com/api/payment_methods/customer_list
[method-detach]: https://docs.stripe.com/api/payment_methods/detach
[method-list]: https://docs.stripe.com/api/payment_methods/list
[method-object]: https://docs.stripe.com/api/payment_methods/object.md
[method-support]: https://docs.stripe.com/payments/payment-methods/payment-method-support.md
[paypal]: https://docs.stripe.com/payments/paypal.md
[pi-confirm]: https://docs.stripe.com/api/payment_intents/confirm.md
[pi-create]: https://docs.stripe.com/api/payment_intents/create
[pi-object]: https://docs.stripe.com/api/payment_intents/object
[r-attached]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testPaymentSheetLoadAndConfirmWithPaymentIntentAttachedPaymentMethod/0002_post_v1_payment_intents_pi_3RW1PFFY0qyl6XeW1c5Mc41w_confirm.tail
[r-checkout-decline]: ../../../src/test/resources/stripe-ios-recorded-traffic/CheckoutConfirmationFunctionalTests/testconfirmwithdeclinedcardallowsretrywithvalidcard/0004_post_v1_checkout_client_cs_test_a16zwjB2W92T7K1rsfTdZFaTuVGUvRcAogIlG1J7DdFWdtj51dqYfmml1X_confirm.tail
[r-copy-expiry]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentwithpaymentsorchestration/0001_post_v1_payment_intents_pi_3T4q8nFRhicYlEF70UH3R6pA_confirm.tail
[r-create-token]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCreateCardTokenAsync/0000_post_v1_tokens.tail
[r-decline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0002_post_v1_payment_intents_pi_3RW1OTFY0qyl6XeW1v2ixP94_confirm.tail
[r-decline-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0006_post_v1_setup_intents_seti_1RW1OVFY0qyl6XeWTBEXiXIe_confirm.tail
[r-inline-missing]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[r-inline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testConfirmCardWithoutNetworkParam/0001_post_v1_payment_intents_pi_3SHqvTFY0qyl6XeW1L2WGE3T_confirm.tail
[r-inline-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/StripeAPIBridgeNetworkTests/testConfirmSetupIntent/0001_post_v1_setup_intents_seti_1RxtukFY0qyl6XeWvxRtOLup_confirm.tail
[r-invalid-type]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/PaymentSheetLoaderTest/testPaymentSheetLoadDeferredIntentFails/0000_get_v1_elements_sessions.tail
[r-method]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentMethodFunctionalTest/testCreateCardPaymentMethod/0000_post_v1_payment_methods.tail
[r-new-decline]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/PaymentSheetAPITest/testDeferredConfirmnewinsufficientfundscard/0000_post_v1_payment_methods.tail
[r-token-invalid]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCardTokenCreationWithInvalidParams/0000_post_v1_tokens.tail
[r-token-year]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCardTokenCreationWithExpiredCard/0000_post_v1_tokens.tail
[r-unknown-pm]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsavedpmsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail
[r-year]: ../../../src/test/resources/stripe-ios-recorded-traffic/StripeAPIBridgeNetworkTests/testCreatePaymentMethod/0000_post_v1_payment_methods.tail
[selection-change]: https://docs.stripe.com/changelog/2023-08-16/automatic-payment-methods.md
[si-confirm]: https://docs.stripe.com/api/setup_intents/confirm.md
[si-create]: https://docs.stripe.com/api/setup_intents/create
[si-object]: https://docs.stripe.com/api/setup_intents/object
[spec-2026-07-29.dahlia]: https://raw.githubusercontent.com/stripe/openapi/19be337d65af244fed355eaeb144de6dbeea82f1/latest/openapi.spec3.json
[spec-2026-08-26.dahlia]: https://raw.githubusercontent.com/stripe/openapi/9ac29c7795ab21c7711b4bc25bb2dd739552a5fa/latest/openapi.spec3.json
[spec-2026-10-28.endive]: https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json
[testing]: https://docs.stripe.com/testing.md
