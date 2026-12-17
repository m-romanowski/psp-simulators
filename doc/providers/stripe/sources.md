# Stripe Sources

## Evidence

| Evidence | Scope |
|---|---|
| Rule | Stripe API pages linked at each fact; [API versions][api-versions], [upgrades] and immutable OpenAPI sources below |
| Example | Published examples and SDK sources: [Java form encoder][java-form]; [Java][java-ephemeral] and [Node][node-ephemeral] ephemeral-key creation; [iOS][ios-sdk] `STPAPIClient.swift`, `STPAPIClient+Payments.swift`; [Android][android-sdk] `ApiVersion.kt`, `RequestHeadersFactory.kt`, `StripeApiRepository.kt`, `EphemeralKeyFixtures.kt`, `EphemeralKeyManager` |
| Probe | No-key POST to [Stripe][no-key], without account/version, 2026-09-28; [Stripe-owned iOS recordings][recordings] use publishable keys and `Stripe-Version: 2020-08-27`; linked developer reports retain their separate scope |
| Decision / inference | Simulator choices and inferred statuses are labeled at their facts; they are not observed Stripe responses |
| Versioned inputs | [Endive create parameters][versioned-create] and corresponding PI/SI create/confirm/object pages at `2026-08-26.dahlia`; immutable schemas determine historical inputs, not the page's version query |
| Reported publishable refusal | [2017 stripe-php `GET /v1/account` trace][pk-report]: 403, “This API call cannot be made with a publishable API key. Please use a secret API key.”; [simulator error](errors.md#authentication-and-version-errors) uses published code wording |
| Expansion reports | [2025 Subscription create][expand-report] refused `payment_intent`; [2017 Charges list][python-expand-report] suggested `data.application` for `application`; [2020 Plans list][node-expand-report] did the same for `tiers`; [2017 Events thread][event-expand-report] gives the event-path examples in [expansion errors](errors.md#parameter-and-expansion-errors). Reports provide no status/type/param |
| Non-expandable observation | [2025 PK intent retrieve][r-ignored] with `expand[0]=metadata` and `client_secret`: HTTP 200, no `metadata`; no secret-key counterpart recorded |
| Recording corpus | Two invalid-key 401s have no version header; PM creation: 132 responses, three requests sent metadata, none returned it; inline confirms: 34 PI and 13 SI HTTP 200 responses |

## Recording References

Recording references (probe):

| Reference | Recording | Location |
|---|---|---|
| `r-method` | [STPPaymentMethodFunctionalTest/testCreateCardPaymentMethod/0000_post_v1_payment_methods.tail][r-method] | committed recording |
| `r-attached` | [PaymentSheetAPITest/testPaymentSheetLoadAndConfirmWithPaymentIntentAttachedPaymentMethod/0002_post_v1_payment_intents_pi_3RW1PFFY0qyl6XeW1c5Mc41w_confirm.tail][r-attached] | committed recording |
| `r-decline-pi` | [PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0002_post_v1_payment_intents_pi_3RW1OTFY0qyl6XeW1v2ixP94_confirm.tail][r-decline-pi] | committed recording |
| `r-decline-si` | [PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0006_post_v1_setup_intents_seti_1RW1OVFY0qyl6XeWTBEXiXIe_confirm.tail][r-decline-si] | committed recording |
| `r-checkout-decline` | [CheckoutConfirmationFunctionalTests/testconfirmwithdeclinedcardallowsretrywithvalidcard/0004_post_v1_checkout_client_cs_test_a16zwjB2W92T7K1rsfTdZFaTuVGUvRcAogIlG1J7DdFWdtj51dqYfmml1X_confirm.tail][r-checkout-decline] | committed recording |
| `r-link` | [PaymentSheetLPMConfirmFlowTests/testLinkCardConfirmFlows/0002_get_v1_payment_intents_pi_3UVdlcGoesj9fw9Q1dp9Xowy.tail][r-link] | committed recording |
| `r-apple` | [CheckoutApplePayContextFunctionalTest/testCompletesPayment/0005_get_v1_payment_intents_pi_3UVe60Lu5o3P18Zp1ny1phsB.tail][r-apple] | committed recording |
| `r-wrong-secret` | [STPPaymentIntentFunctionalTest/testRetrieveWithWrongSecret/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail][r-wrong-secret] | committed recording |
| `r-mismatched` | [STPPaymentIntentFunctionalTest/testRetrieveMismatchedPublishableKey/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail][r-mismatched] | committed recording |
| `r-inline-missing` | [STPPaymentHandlerFunctionalTests/testconfirmsetupintentsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail][r-inline-missing] | committed recording |
| `r-missing-pm` | [STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail][r-missing-pm] | committed recording |
| `r-inline-pi` | [STPPaymentIntentFunctionalTest/testConfirmCardWithoutNetworkParam/0001_post_v1_payment_intents_pi_3SHqvTFY0qyl6XeW1L2WGE3T_confirm.tail][r-inline-pi] | committed recording |
| `r-inline-si` | [StripeAPIBridgeNetworkTests/testConfirmSetupIntent/0001_post_v1_setup_intents_seti_1RxtukFY0qyl6XeWvxRtOLup_confirm.tail][r-inline-si] | committed recording |
| `r-year` | [StripeAPIBridgeNetworkTests/testCreatePaymentMethod/0000_post_v1_payment_methods.tail][r-year] | committed recording |
| `r-unknown-pm` | [STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsavedpmsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail][r-unknown-pm] | upstream recording |
| `r-unknown-si` | [STPPaymentHandlerFunctionalTests/testconfirmsetupintentsavedpmsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail][r-unknown-si] | upstream recording |
| `r-bad-si` | [STPApplePayContextFunctionalTest/testBadSetupIntentClientSecretErrors/0002_get_v1_setup_intents_seti_bad.tail][r-bad-si] | upstream recording |
| `r-ignored` | [StripeAPIBridgeNetworkTests/testRetrievePaymentIntent/0001_get_v1_payment_intents_pi_3RVwmeFY0qyl6XeW1AaJQfeN.tail][r-ignored] | upstream recording |
| `r-invalid-network` | [STPPaymentIntentFunctionalTest/testConfirmCardWithInvalidNetworkParam/0001_post_v1_payment_intents_pi_3SHqvRFY0qyl6XeW0YHitP0Y_confirm.tail][r-invalid-network] | upstream recording |
| `r-invalid-type` | [PaymentSheetLoaderTest/testPaymentSheetLoadDeferredIntentFails/0000_get_v1_elements_sessions.tail][r-invalid-type] | upstream recording |
| `r-token-invalid` | [STPCardFunctionalTest/testCardTokenCreationWithInvalidParams/0000_post_v1_tokens.tail][r-token-invalid] | upstream recording |
| `r-token-year` | [STPCardFunctionalTest/testCardTokenCreationWithExpiredCard/0000_post_v1_tokens.tail][r-token-year] | upstream recording |
| `r-token-cvc` | [STPCardFunctionalTest/testInvalidCVC/0000_post_v1_tokens.tail][r-token-cvc] | upstream recording |
| `r-copy-expiry` | [STPPaymentHandlerFunctionalTests/testconfirmpaymentintentwithpaymentsorchestration/0001_post_v1_payment_intents_pi_3T4q8nFRhicYlEF70UH3R6pA_confirm.tail][r-copy-expiry] | upstream recording |
| `r-unknown-param` | [STPPaymentMethodModernTest/testCreateCardPaymentMethodWithAdditionalAPIStuff/0000_post_v1_payment_methods.tail][r-unknown-param] | upstream recording |
| `r-create-token` | [STPCardFunctionalTest/testCreateCardTokenAsync/0000_post_v1_tokens.tail][r-create-token] | upstream recording |
| `r-pk-error` | [StripeAPIBridgeNetworkTests/testPKPaymentError/0000_post_v1_tokens.tail][r-pk-error] | upstream recording |
| `r-new-decline` | [PaymentSheetAPITest/testDeferredConfirmnewinsufficientfundscard/0000_post_v1_payment_methods.tail][r-new-decline] | upstream recording |

## OpenAPI Snapshots

Immutable OpenAPI provenance (**rule**, [openapi]): `info.version`, full source commit and URL accompany each response snapshot.

| Version | Source commit | Response snapshot |
|---|---|---|
| `2020-03-02` | [0e77e37c1ad9375293fb8cc397130b9e4ed31393][spec-2020-03-02] | [2020-03-02.json](../../../src/test/resources/stripe-openapi/2020-03-02.json) |
| `2020-08-27` | [adae467392d46f04ac1afca7b96e7d471c647e1c][spec-2020-08-27] | [2020-08-27.json](../../../src/test/resources/stripe-openapi/2020-08-27.json) |
| `2025-03-31.basil` | [072fe51d85959b0ca71c1296b32725c14a78f4a8][spec-2025-03-31.basil] | [2025-03-31.basil.json](../../../src/test/resources/stripe-openapi/2025-03-31.basil.json) |
| `2025-04-30.basil` | [46e685e34c4fc7f56e8696936db2554e0c5b0fc1][spec-2025-04-30.basil] | [2025-04-30.basil.json](../../../src/test/resources/stripe-openapi/2025-04-30.basil.json) |
| `2025-05-28.basil` | [6c7b45018fdeb279042e6f74c5141efe1e90b3d6][spec-2025-05-28.basil] | [2025-05-28.basil.json](../../../src/test/resources/stripe-openapi/2025-05-28.basil.json) |
| `2025-06-30.basil` | [1729cb1360263b054abb3c5146548630a86fb68c][spec-2025-06-30.basil] | [2025-06-30.basil.json](../../../src/test/resources/stripe-openapi/2025-06-30.basil.json) |
| `2025-07-30.basil` | [805a9b8cc62f35d2673b28c34ca5fa27d0650b8b][spec-2025-07-30.basil] | [2025-07-30.basil.json](../../../src/test/resources/stripe-openapi/2025-07-30.basil.json) |
| `2025-08-27.basil` | [62fbe0713198e910b8843f70fdcd351be3ec979c][spec-2025-08-27.basil] | [2025-08-27.basil.json](../../../src/test/resources/stripe-openapi/2025-08-27.basil.json) |
| `2025-09-30.clover` | [053c4b35b25fdb4b8f2afa4294a046026715f820][spec-2025-09-30.clover] | [2025-09-30.clover.json](../../../src/test/resources/stripe-openapi/2025-09-30.clover.json) |
| `2025-10-29.clover` | [260f91c74e44bcd2a819bac9428f6c9e57360105][spec-2025-10-29.clover] | [2025-10-29.clover.json](../../../src/test/resources/stripe-openapi/2025-10-29.clover.json) |
| `2025-11-17.clover` | [8820133ae30a4b968ea20d803c51f639ab5461c6][spec-2025-11-17.clover] | [2025-11-17.clover.json](../../../src/test/resources/stripe-openapi/2025-11-17.clover.json) |
| `2025-12-15.clover` | [ed93b94259c55782b8b04e01f4ffdaa2872e9bcd][spec-2025-12-15.clover] | [2025-12-15.clover.json](../../../src/test/resources/stripe-openapi/2025-12-15.clover.json) |
| `2026-01-28.clover` | [d0f9e4c144d0927877afa13586f6efc78da5b0fc][spec-2026-01-28.clover] | [2026-01-28.clover.json](../../../src/test/resources/stripe-openapi/2026-01-28.clover.json) |
| `2026-02-25.clover` | [d608561910d9b3a8c36da7bb503a51d8c201618f][spec-2026-02-25.clover] | [2026-02-25.clover.json](../../../src/test/resources/stripe-openapi/2026-02-25.clover.json) |
| `2026-03-25.dahlia` | [5146460c7a0c6dfcf9d4c92d1b0abab58719c6ff][spec-2026-03-25.dahlia] | [2026-03-25.dahlia.json](../../../src/test/resources/stripe-openapi/2026-03-25.dahlia.json) |
| `2026-04-22.dahlia` | [0ed1633f1840f4d46b6b7d938a5b8c8662924495][spec-2026-04-22.dahlia] | [2026-04-22.dahlia.json](../../../src/test/resources/stripe-openapi/2026-04-22.dahlia.json) |
| `2026-05-27.dahlia` | [eebb74e2089c37baf2d3ccf322e7a30927dd4abf][spec-2026-05-27.dahlia] | [2026-05-27.dahlia.json](../../../src/test/resources/stripe-openapi/2026-05-27.dahlia.json) |
| `2026-06-24.dahlia` | [a2de9917ac9c7be3ba11abd5151b5c2df3add59e][spec-2026-06-24.dahlia] | [2026-06-24.dahlia.json](../../../src/test/resources/stripe-openapi/2026-06-24.dahlia.json) |
| `2026-07-29.dahlia` | [19be337d65af244fed355eaeb144de6dbeea82f1][spec-2026-07-29.dahlia] | [2026-07-29.dahlia.json](../../../src/test/resources/stripe-openapi/2026-07-29.dahlia.json) |
| `2026-08-26.dahlia` | [9ac29c7795ab21c7711b4bc25bb2dd739552a5fa][spec-2026-08-26.dahlia] | [2026-08-26.dahlia.json](../../../src/test/resources/stripe-openapi/2026-08-26.dahlia.json) |
| `2026-09-30.endive` | [969d8c308ea65b6dbdef4b6b4a71904027a010b8][spec-2026-09-30.endive] | [2026-09-30.endive.json](../../../src/test/resources/stripe-openapi/2026-09-30.endive.json) |
| `2026-10-28.endive` | [51610f5f061c9723730582a7638b8cc0e646640d][spec-2026-10-28.endive] | [2026-10-28.endive.json](../../../src/test/resources/stripe-openapi/2026-10-28.endive.json) |

[android-sdk]: https://github.com/stripe/stripe-android
[api-versions]: https://docs.stripe.com/api-versions.md
[event-expand-report]: https://groups.google.com/a/lists.stripe.com/g/api-discuss/c/GN--PqYSzQs
[expand-report]: https://forum.adalo.com/t/stripe-subscription-component-error/56346
[ios-sdk]: https://github.com/stripe/stripe-ios
[java-ephemeral]: https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/service/EphemeralKeyService.java
[java-form]: https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/net/FormEncoder.java
[no-key]: https://api.stripe.com/v1/payment_intents
[node-ephemeral]: https://github.com/stripe/stripe-node/blob/master/src/resources/EphemeralKeys.ts
[node-expand-report]: https://github.com/stripe/stripe-node/issues/1007
[openapi]: https://github.com/stripe/openapi
[pk-report]: https://mage2.pro/t/topic/4773
[python-expand-report]: https://github.com/stripe/stripe-python/issues/316
[r-apple]: ../../../src/test/resources/stripe-ios-recorded-traffic/CheckoutApplePayContextFunctionalTest/testCompletesPayment/0005_get_v1_payment_intents_pi_3UVe60Lu5o3P18Zp1ny1phsB.tail
[r-attached]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testPaymentSheetLoadAndConfirmWithPaymentIntentAttachedPaymentMethod/0002_post_v1_payment_intents_pi_3RW1PFFY0qyl6XeW1c5Mc41w_confirm.tail
[r-bad-si]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPApplePayContextFunctionalTest/testBadSetupIntentClientSecretErrors/0002_get_v1_setup_intents_seti_bad.tail
[r-checkout-decline]: ../../../src/test/resources/stripe-ios-recorded-traffic/CheckoutConfirmationFunctionalTests/testconfirmwithdeclinedcardallowsretrywithvalidcard/0004_post_v1_checkout_client_cs_test_a16zwjB2W92T7K1rsfTdZFaTuVGUvRcAogIlG1J7DdFWdtj51dqYfmml1X_confirm.tail
[r-copy-expiry]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentwithpaymentsorchestration/0001_post_v1_payment_intents_pi_3T4q8nFRhicYlEF70UH3R6pA_confirm.tail
[r-create-token]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCreateCardTokenAsync/0000_post_v1_tokens.tail
[r-decline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0002_post_v1_payment_intents_pi_3RW1OTFY0qyl6XeW1v2ixP94_confirm.tail
[r-decline-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0006_post_v1_setup_intents_seti_1RW1OVFY0qyl6XeWTBEXiXIe_confirm.tail
[r-ignored]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/StripeAPIBridgeNetworkTests/testRetrievePaymentIntent/0001_get_v1_payment_intents_pi_3RVwmeFY0qyl6XeW1AaJQfeN.tail
[r-inline-missing]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[r-inline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testConfirmCardWithoutNetworkParam/0001_post_v1_payment_intents_pi_3SHqvTFY0qyl6XeW1L2WGE3T_confirm.tail
[r-inline-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/StripeAPIBridgeNetworkTests/testConfirmSetupIntent/0001_post_v1_setup_intents_seti_1RxtukFY0qyl6XeWvxRtOLup_confirm.tail
[r-invalid-network]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentIntentFunctionalTest/testConfirmCardWithInvalidNetworkParam/0001_post_v1_payment_intents_pi_3SHqvRFY0qyl6XeW0YHitP0Y_confirm.tail
[r-invalid-type]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/PaymentSheetLoaderTest/testPaymentSheetLoadDeferredIntentFails/0000_get_v1_elements_sessions.tail
[r-link]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetLPMConfirmFlowTests/testLinkCardConfirmFlows/0002_get_v1_payment_intents_pi_3UVdlcGoesj9fw9Q1dp9Xowy.tail
[r-method]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentMethodFunctionalTest/testCreateCardPaymentMethod/0000_post_v1_payment_methods.tail
[r-mismatched]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testRetrieveMismatchedPublishableKey/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail
[r-missing-pm]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail
[r-new-decline]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/PaymentSheetAPITest/testDeferredConfirmnewinsufficientfundscard/0000_post_v1_payment_methods.tail
[r-pk-error]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/StripeAPIBridgeNetworkTests/testPKPaymentError/0000_post_v1_tokens.tail
[r-token-cvc]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testInvalidCVC/0000_post_v1_tokens.tail
[r-token-invalid]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCardTokenCreationWithInvalidParams/0000_post_v1_tokens.tail
[r-token-year]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCardTokenCreationWithExpiredCard/0000_post_v1_tokens.tail
[r-unknown-param]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentMethodModernTest/testCreateCardPaymentMethodWithAdditionalAPIStuff/0000_post_v1_payment_methods.tail
[r-unknown-pm]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsavedpmsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail
[r-unknown-si]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsavedpmsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[r-wrong-secret]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testRetrieveWithWrongSecret/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail
[r-year]: ../../../src/test/resources/stripe-ios-recorded-traffic/StripeAPIBridgeNetworkTests/testCreatePaymentMethod/0000_post_v1_payment_methods.tail
[recordings]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic
[spec-2020-03-02]: https://raw.githubusercontent.com/stripe/openapi/0e77e37c1ad9375293fb8cc397130b9e4ed31393/openapi/spec3.json
[spec-2020-08-27]: https://raw.githubusercontent.com/stripe/openapi/adae467392d46f04ac1afca7b96e7d471c647e1c/openapi/spec3.json
[spec-2025-03-31.basil]: https://raw.githubusercontent.com/stripe/openapi/072fe51d85959b0ca71c1296b32725c14a78f4a8/openapi/spec3.json
[spec-2025-04-30.basil]: https://raw.githubusercontent.com/stripe/openapi/46e685e34c4fc7f56e8696936db2554e0c5b0fc1/openapi/spec3.json
[spec-2025-05-28.basil]: https://raw.githubusercontent.com/stripe/openapi/6c7b45018fdeb279042e6f74c5141efe1e90b3d6/openapi/spec3.json
[spec-2025-06-30.basil]: https://raw.githubusercontent.com/stripe/openapi/1729cb1360263b054abb3c5146548630a86fb68c/openapi/spec3.json
[spec-2025-07-30.basil]: https://raw.githubusercontent.com/stripe/openapi/805a9b8cc62f35d2673b28c34ca5fa27d0650b8b/openapi/spec3.json
[spec-2025-08-27.basil]: https://raw.githubusercontent.com/stripe/openapi/62fbe0713198e910b8843f70fdcd351be3ec979c/openapi/spec3.json
[spec-2025-09-30.clover]: https://raw.githubusercontent.com/stripe/openapi/053c4b35b25fdb4b8f2afa4294a046026715f820/openapi/spec3.json
[spec-2025-10-29.clover]: https://raw.githubusercontent.com/stripe/openapi/260f91c74e44bcd2a819bac9428f6c9e57360105/openapi/spec3.json
[spec-2025-11-17.clover]: https://raw.githubusercontent.com/stripe/openapi/8820133ae30a4b968ea20d803c51f639ab5461c6/openapi/spec3.json
[spec-2025-12-15.clover]: https://raw.githubusercontent.com/stripe/openapi/ed93b94259c55782b8b04e01f4ffdaa2872e9bcd/openapi/spec3.json
[spec-2026-01-28.clover]: https://raw.githubusercontent.com/stripe/openapi/d0f9e4c144d0927877afa13586f6efc78da5b0fc/latest/openapi.spec3.json
[spec-2026-02-25.clover]: https://raw.githubusercontent.com/stripe/openapi/d608561910d9b3a8c36da7bb503a51d8c201618f/latest/openapi.spec3.json
[spec-2026-03-25.dahlia]: https://raw.githubusercontent.com/stripe/openapi/5146460c7a0c6dfcf9d4c92d1b0abab58719c6ff/latest/openapi.spec3.json
[spec-2026-04-22.dahlia]: https://raw.githubusercontent.com/stripe/openapi/0ed1633f1840f4d46b6b7d938a5b8c8662924495/latest/openapi.spec3.json
[spec-2026-05-27.dahlia]: https://raw.githubusercontent.com/stripe/openapi/eebb74e2089c37baf2d3ccf322e7a30927dd4abf/latest/openapi.spec3.json
[spec-2026-06-24.dahlia]: https://raw.githubusercontent.com/stripe/openapi/a2de9917ac9c7be3ba11abd5151b5c2df3add59e/latest/openapi.spec3.json
[spec-2026-07-29.dahlia]: https://raw.githubusercontent.com/stripe/openapi/19be337d65af244fed355eaeb144de6dbeea82f1/latest/openapi.spec3.json
[spec-2026-08-26.dahlia]: https://raw.githubusercontent.com/stripe/openapi/9ac29c7795ab21c7711b4bc25bb2dd739552a5fa/latest/openapi.spec3.json
[spec-2026-09-30.endive]: https://raw.githubusercontent.com/stripe/openapi/969d8c308ea65b6dbdef4b6b4a71904027a010b8/latest/openapi.spec3.json
[spec-2026-10-28.endive]: https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json
[upgrades]: https://docs.stripe.com/upgrades.md
[versioned-create]: https://docs.stripe.com/api/payment_intents/create.md?api-version=2026-10-28.endive
