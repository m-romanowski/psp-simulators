# Stripe Test Data

## Test Cards

Card mappings: **rule** [testing-declines], [declines]; alias/setup qualifications are in the rules table below.

| Card number | Suffix after `pm_card_` | `code` | `decline_code` | Failed operation |
|---|---|---|---|---|
| `4000000000000002` | `visa_chargeDeclined`, `chargeDeclined` | `card_declined` | `generic_decline` | PI confirmation and SI confirmation |
| `4000000000009995` | `visa_chargeDeclinedInsufficientFunds`, `chargeDeclinedInsufficientFunds` | `card_declined` | `insufficient_funds` | PI confirmation and SI confirmation |
| `4000000000009987` | `visa_chargeDeclinedLostCard`, `chargeDeclinedLostCard` | `card_declined` | `lost_card` | PI confirmation and SI confirmation |
| `4000000000009979` | `visa_chargeDeclinedStolenCard`, `chargeDeclinedStolenCard` | `card_declined` | `stolen_card` | PI confirmation and SI confirmation |
| `4000000000000069` | `chargeDeclinedExpiredCard`, `visa_chargeDeclinedExpiredCard` | `expired_card` | — | PI confirmation and SI confirmation |
| `4000000000000127` | `chargeDeclinedIncorrectCvc`, `visa_chargeDeclinedIncorrectCvc` | `incorrect_cvc` | — | PI confirmation and SI confirmation when CVC supplied |
| `4000000000000119` | `chargeDeclinedProcessingError`, `visa_chargeDeclinedProcessingError` | `processing_error` | — | PI confirmation and SI confirmation |
| `4000000000006975` | `visa_chargeDeclinedVelocityLimitExceeded`, `chargeDeclinedVelocityLimitExceeded` | `card_declined` | `card_velocity_exceeded` | PI confirmation and SI confirmation |
| `4000000000000341` | `chargeCustomerFail`, `visa_chargeCustomerFail` | `card_declined` | `generic_decline` | PI confirmation; SI confirmation succeeds and attaches |
| `4242424242424241` | — | `incorrect_number` | — | [Card creation](errors.md#card-creation-errors); no method created |
| `4242424242424242` | `visa` | — | — | None; success card |

| Rule | Contract | Evidence |
|---|---|---|
| Catalogue | Each number, named PaymentMethod and corresponding `tok_` spelling has the same behavior; method creation and intent creation without confirmation do not attempt payment | rule [testing-declines] |
| Names | Published issuer-decline names have `visa_`; expired, CVC, processing and `chargeCustomerFail` names do not. Other spellings above are compatibility aliases | rule [testing]; decision (aliases) |
| Precedence | Matching explicit scenario, else card behavior, else success; applies to PI create/confirm/capture and SI confirm. A rule for another operation does not override the card | decision |
| Rule identity | For copies, `paymentMethodId` matches the published source id on the copying request and later operations; otherwise match the fixture/created method id | decision |
| Confirmation | Includes `confirm=true` create and `/confirm`, automatic/manual capture, on-/off-session; supported non-3DS declines have no published off-session distinction | rule [testing] |
| Capture | No separate issuer failure for these cards after authorization. Authorization allowed by a scenario can be captured | rule [testing]; decision (no invented second decline) |
| Attachment | Issuer-decline cards fail setup and remain unattached. `chargeCustomerFail` succeeds at setup and remains attached after its charge declines; [attachment surface](payment-lifecycle.md#setupintents) | rule [testing]; probe [r-decline-si]; decision (SI as attachment, successful setup and generic reason for `chargeCustomerFail`) |
| CVC | Omission skips incorrect-CVC behavior. Named methods/tokens imply the check was supplied. Store behavior name, never PAN/CVC | rule [testing]; decision (named input, storage) |
| Legacy cards | Known copies recover behavior from `copied_from`; older PAN-free raw cards/fixtures under ordinary ids have none because last4 cannot identify a card. Held methods named by published decline ids retain their id's outcome | decision |
| Decline representation | [Issuer errors](errors.md#issuer-errors), [embedded objects](errors.md#required-error-shape), [failed charges](payment-lifecycle.md#charges), [idempotent replay](request-handling.md#idempotency) | probe [r-decline-pi], [r-decline-si], [r-checkout-decline]; decision |
| Authentication scenario | Explicit `authentication_required` decline in [issuer errors](errors.md#issuer-errors); card-driven authentication is [outside the contract](README.md#what-still-cannot-be-trusted-here) | example [without-auth]; decision |

## Seeded Personas

One Customer and saved card per persona (**decision**); shared rules: [Seeded Personas](../../core/README.md#seeded-personas).

| Persona | Intent | Scenario preset |
|---|---|---|
| `stripe-customer-with-visa-success` | `a-saved-card-that-succeeds` | `preauth-success-capture-success` |
| `stripe-customer-with-visa-that-is-declined` | `a-saved-card-that-is-declined` | `preauth-success-capture-decline` |
| `stripe-customer-whose-capture-answer-is-lost` | `a-saved-card-whose-capture-answer-is-lost` | `capture-accepted-response-lost` |

| Seeded field | Value | Evidence |
|---|---|---|
| `alias` | Persona name | decision |
| `ownerId` | `a-customer-stripe-holds-a-card-for` | decision |
| `type` | `card` | decision |
| `providerIds.paymentMethodId`, `providerIds.customerId` | Fresh ids with the [creation formats](request-handling.md#resource-identifiers), never the published test id itself | decision |
| `last4` | `4242` | rule [testing] |
| `expMonth`, `expYear` | `12`, `2030`; test cards accept any future date | rule [testing]; decision (values) |
| `brand`, `funding` | `visa`, `credit` | rule [testing]; probe [r-method] |
| Scope | Each persona mints its own ids, so all can coexist in a run; seed into the run's configured Stripe account and use that account's key | decision |

## Published Test Behaviour Not Modelled

Evidence: rule [testing]; simulator boundary: decision.

| Published group | Cards and ids | Simulator behavior |
|---|---|---|
| Authentication/setup | `4000002500003155`, `4000002760003184`, `4000003800000446`, `4000008260003178`; `authenticationRequiredOnSetup`, `authenticationRequired`, `authenticationRequiredSetupForOffSession`, `authenticationRequiredChargeDeclinedInsufficientFunds` | Scenario controls outcome; [authentication boundary](README.md#what-still-cannot-be-trusted-here) |
| 3DS/mobile challenges | Testing's 3DS support/mobile challenge tables, including `4000000000003220`, `pm_card_threeDSecure2Required` | Scenario controls outcome; [authentication boundary](README.md#what-still-cannot-be-trusted-here) |
| Radar/fraud review/captcha/disputes | Testing's corresponding tables, including `4100000000000019`, `4000000000004954`, `4000000000009235`, `4000000000000259` | No risk engine, review, captcha or dispute lifecycle |
| Refund timing/balance availability | `4000000000007726`, `4000000000005126`, `pm_card_pendingRefund`, `pm_card_refundFail`, `pm_card_bypassPending`, `pm_card_bypassPendingInternational` and corresponding testing-table cards | No card-driven refund/balance behavior |
| Terminal/non-card | Testing's PIN/Terminal cards and non-card values | No Terminal/non-card test-value outcomes |

Out-of-scope ids use the [permissive test-id handling](payment-methods.md#inline-methods-and-test-id-copies); numbers create ordinary card methods.

[declines]: https://docs.stripe.com/declines/codes
[r-checkout-decline]: ../../../src/test/resources/stripe-ios-recorded-traffic/CheckoutConfirmationFunctionalTests/testconfirmwithdeclinedcardallowsretrywithvalidcard/0004_post_v1_checkout_client_cs_test_a16zwjB2W92T7K1rsfTdZFaTuVGUvRcAogIlG1J7DdFWdtj51dqYfmml1X_confirm.tail
[r-decline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0002_post_v1_payment_intents_pi_3RW1OTFY0qyl6XeW1v2ixP94_confirm.tail
[r-decline-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0006_post_v1_setup_intents_seti_1RW1OVFY0qyl6XeWTBEXiXIe_confirm.tail
[r-method]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentMethodFunctionalTest/testCreateCardPaymentMethod/0000_post_v1_payment_methods.tail
[testing]: https://docs.stripe.com/testing.md
[testing-declines]: https://docs.stripe.com/testing.md#declined-payments
[without-auth]: https://docs.stripe.com/payments/without-card-authentication
