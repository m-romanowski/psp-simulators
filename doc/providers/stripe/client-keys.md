# Stripe Client Keys

## Publishable Key

[Route access](README.md#routes), [key configuration](README.md#account-settings), [secret refusal messages](errors.md#client-secret-errors).

| Rule | Contract | Evidence |
|---|---|---|
| Recorded visibility | PI omits `customer`, `metadata`, `latest_charge`, `amount_received`, `amount_capturable`; SI omits `customer`, `metadata`, `latest_attempt`, `mandate`. Recorded allowlists below exceed page badges | probe [recordings]; rule (badges) [pi-object], [si-object] |
| Permission | Client key can identify the account and create tokens/PMs, not read account data or create charges | rule [keys] |
| Intent retrieval | `client_secret` in query; return a subset | rule [pi-retrieve], [si-retrieve] |
| Mobile request example | PaymentSheet retrieves/confirms with `expand[0]=payment_method`; confirm sends `payment_method` and `use_stripe_sdk=true` in addition to the secret. Unread fields follow [omissions](README.md#what-still-cannot-be-trusted-here) | probe [r-valid-pi], [r-valid-si]; example [ios-sdk] |
| Intent confirm | `client_secret` in body; same operation, scenarios, selection and redirect rules as secret-key confirmation | rule [pi-confirm], [si-confirm]; decision (same core) |
| Secret validation | After key/version/form, before idempotency: require nonblank scalar → find own account/run intent → compare exact secret. Refusals have no state/key effect | rule (required) [pi-confirm], [si-confirm]; probe [r-wrong-secret], [r-mismatched]; decision (order/malformed/SI wording) |
| Secret-key request | Does not read `client_secret` | inference: published requirement is only for publishable keys |
| Manual confirmation | Stripe requires a secret key for `confirmation_method=manual`; this field is not modelled, so no simulator intent is manual | rule [pi-confirm]; decision |
| Reduction | Apply recursively on fresh/replayed answers, errors, lists, includables and event envelopes, at any depth; expanded Customer/Charge/Refund becomes its id; PM loses metadata and reduces nested relations | decision; rule [keys]; probe [r-attached], [r-decline-pi] |
| Expansion | Validate paths normally; apply the reduction above | probe (PM customer id) [r-attached]; decision (other relations) |
| Allowlist | A listed but unmodelled member stays absent; [omissions](README.md#what-still-cannot-be-trusted-here) | probe [recordings]; rule (schema badges) [pi-object], [si-object] |

| Object | Publishable allowlist | Evidence |
|---|---|---|
| PaymentIntent | `allowed_payment_method_types`, `amount`, `amount_details`, `amount_subtotal`, `automatic_payment_methods`, `canceled_at`, `cancellation_reason`, `capture_method`, `client_secret`, `confirmation_method`, `created`, `currency`, `description`, `excluded_payment_method_types`, `id`, `last_payment_error`, `livemode`, `next_action`, `object`, `payment_method`, `payment_method_configuration_details`, `payment_method_options`, `payment_method_types`, `processing`, `receipt_email`, `setup_future_usage`, `shipping`, `source`, `status`, `total_details` | probe [recordings]: 1996 successful PI responses |
| SetupIntent | `allowed_payment_method_types`, `automatic_payment_methods`, `cancellation_reason`, `client_secret`, `created`, `description`, `excluded_payment_method_types`, `id`, `last_setup_error`, `livemode`, `next_action`, `object`, `payment_method`, `payment_method_configuration_details`, `payment_method_options`, `payment_method_types`, `status`, `usage` | probe [recordings]: 442 successful SI responses |
| PaymentMethod | [Full object](payment-methods.md#paymentmethods) except `metadata` | probe [r-method] |

## Ephemeral Keys

| Property | Contract | Evidence |
|---|---|---|
| Published create input | Optional `customer`, `issuing_card`, `nonce`, `verification_session`; “short-lived API key for a given resource” | rule [ephemeral-create] |
| Simulator resource | `customer` only; [missing-resource error](errors.md#resource-and-method-errors) | decision |
| Object | `id`, `object=ephemeral_key`, `associated_objects`, `created`, `expires`, `livemode`, `secret`; customer association contains `type=customer`, string `id` | rule/example [ephemeral-object]; [schema extension](api-versions.md#response-conformance) |
| TTL | One hour; example `expires-created=3600`, no prose TTL guarantee | inference [ephemeral-object] |
| Wire credential | Bearer secret; [id/secret shapes](request-handling.md#resource-identifiers), [own-customer routes](README.md#routes); expired/foreign resource or operation [refuses](errors.md#authentication-and-version-errors) | example [ephemeral-object], [android-sdk]; decision |
| Published example shapes | `ephkey_` + 24 alphanumerics; `ek_test_` + 82 base64url characters. Example secret encodes account `acct_1M2JTkLkdIwHu7ix` and `2SYuDQF6sHYNYQsGFohUjpWFKPNVh4w`, not its own key id; no normative shape/width stated | example [ephemeral-object] |
| SDK parsing | Android fixtures pair `ephkey_123` with `ek_test_123`; parser treats secret as opaque | example [android-sdk] |
| Version creation | Server SDK requires an explicit version for the mobile client; direct HTTP without it uses [account resolution](api-versions.md#answered-versions), since API's missing-header refusal is unpublished | example [java-ephemeral], [node-ephemeral], [android-sdk]; decision |
| Legacy invalid stems | Invalid rows using secret stem for id, or ephemeral-id stem for Customer/PM/SI/Charge, are removed, not renamed; lookups use id/secret without parsing id | decision: a renamed short-lived id was never handed to its client |

[android-sdk]: https://github.com/stripe/stripe-android
[ephemeral-create]: https://docs.stripe.com/api/ephemeral_keys/create
[ephemeral-object]: https://docs.stripe.com/api/ephemeral_keys/object
[ios-sdk]: https://github.com/stripe/stripe-ios
[java-ephemeral]: https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/service/EphemeralKeyService.java
[keys]: https://docs.stripe.com/keys.md
[node-ephemeral]: https://github.com/stripe/stripe-node/blob/master/src/resources/EphemeralKeys.ts
[pi-confirm]: https://docs.stripe.com/api/payment_intents/confirm.md
[pi-object]: https://docs.stripe.com/api/payment_intents/object
[pi-retrieve]: https://docs.stripe.com/api/payment_intents/retrieve.md
[r-attached]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testPaymentSheetLoadAndConfirmWithPaymentIntentAttachedPaymentMethod/0002_post_v1_payment_intents_pi_3RW1PFFY0qyl6XeW1c5Mc41w_confirm.tail
[r-decline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0002_post_v1_payment_intents_pi_3RW1OTFY0qyl6XeW1v2ixP94_confirm.tail
[r-method]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentMethodFunctionalTest/testCreateCardPaymentMethod/0000_post_v1_payment_methods.tail
[r-mismatched]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testRetrieveMismatchedPublishableKey/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail
[r-valid-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmvalidsavedcard/0002_get_v1_payment_intents_pi_3RyFvBFY0qyl6XeW1nCMOTKN.tail
[r-valid-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmvalidsavedcard/0012_post_v1_setup_intents_seti_1RyFvFFY0qyl6XeWN8iE5v5p_confirm.tail
[r-wrong-secret]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testRetrieveWithWrongSecret/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail
[recordings]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic
[si-confirm]: https://docs.stripe.com/api/setup_intents/confirm.md
[si-object]: https://docs.stripe.com/api/setup_intents/object
[si-retrieve]: https://docs.stripe.com/api/setup_intents/retrieve.md
