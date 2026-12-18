# Stripe Errors

## Required Error Shape

| Element | Contract | Evidence |
|---|---|---|
| Envelope/type | `{"error": {...}}`. `type` is required/non-null: `api_error`, `card_error`, `idempotency_error`, `invalid_request_error` | rule [errors] |
| Published attributes | `advice_code`, `charge`, `code`, `decline_code`, `doc_url`, `message`, `network_advice_code`, `network_decline_code`, `param`, `payment_intent`, `payment_method`, `payment_method_type`, `request_log_url`, `setup_intent`, `source`, `type`. Only `type` non-nullable | rule [errors] |
| Message | Nullable, card messages may be shown to users | rule [errors] |
| Documentation link | With code, `https://docs.stripe.com/error-codes#` + code with underscores replaced by dashes (all 180 published anchors). Without code, no `doc_url` | rule [codes], decision (same format at every version) |
| Recorded link format | `2020-08-27` traffic used `https://stripe.com/docs/error-codes/{code-with-dashes}`, version-dependence unpublished | probe [recordings], decision (current anchored form) |
| Embedded PI | Full simulator PI, unchanged for a parameter/state refusal | rule [errors], decision (subset) |
| Embedded SI | Full object on decline. Parameter/state refusal: `id`, `object`, `customer`, `last_setup_error`, `payment_method`, `status` | probe [r-decline-si], [r-unknown-si], decision |
| Declined method | Created/retrievable PM in `error.payment_method` and last error's `payment_method`. Intent's own `payment_method=null`, status `requires_payment_method`. Retry names a method again. An attached method stays attached | probe [r-decline-pi], [r-decline-si], [r-checkout-decline], decision (retry) |
| Reduction/expansion | [Publishable view](client-keys.md#publishable-key), [expansion policy](expansion.md), [withholding](request-handling.md#withholding-and-write-effects) | probe/decision there |
| Missing parameter | `param={name}`, “Missing required param: {name}.” Includes refund/ephemeral targets | probe [r-inline-missing], inference (other missing fields) |
| Vocabulary | Error code, error type and decline code are separate. `card_error` covers payment failures of any method | rule [errors], [error-handling](https://docs.stripe.com/error-handling) |

## Authentication and Version Errors

`—`: omitted.

| Condition | HTTP | Type | Code | Param | Message/header | Evidence |
|---|---|---|---|---|---|---|
| No API key | 401 | `invalid_request_error` | — | — | `WWW-Authenticate: Basic realm="Stripe"`. “You did not provide an API key. You need to provide your API key in the Authorization header, using Bearer auth (e.g. 'Authorization: Bearer YOUR_SECRET_KEY'). See https://stripe.com/docs/api#authentication for details, or we can help at https://support.stripe.com/.” | rule [auth](https://docs.stripe.com/api/authentication), probe: unauthenticated POST [no-key](https://api.stripe.com/v1/payment_intents), 2026-09-28 |
| Unknown key / unconfigured run | 401 | `invalid_request_error` | — | — | “No valid API key provided.” | rule (status) [errors], decision (message) |
| Forbidden publishable route | 403 | `invalid_request_error` | `secret_key_required` | — | “The API key provided is a publishable key, but a secret key is required.” [Version header](api-versions.md#answered-versions), [pre-execution refusal](request-handling.md#idempotency), judged before other parameters | rule (code/text) [codes], probe (403) [pk-report](https://mage2.pro/t/topic/4773), decision (type/order) |
| Ephemeral key expired or outside own resource/operations | 401 | `invalid_request_error` | — | — | Unpublished shape | decision, [scope](README.md#routes) |
| Published but unsupported version | 400 | `invalid_request_error` | — | — | “Stripe-Version {sent} is a published Stripe API version this simulator does not answer. It answers 2025-03-31.basil through 2026-10-28.endive, …” | decision: do not claim unsupported behaviour |
| Published version with beta suffix | 400 | `invalid_request_error` | — | — | “… asks for a beta, and this simulator answers no beta” | decision |
| Real calendar `{date}.{codename}` after `2026-10-28` | 400 | `invalid_request_error` | — | — | “Stripe-Version {sent} is dated after 2026-10-28.endive, the newest Stripe API version this simulator was built with, so it may be a release Stripe published since. …” | decision: distinguish future from invalid |
| Other version, including `2026-08-26.DAHLIA` | 400 | `invalid_request_error` | — | — | “Invalid Stripe API version: {sent}” | decision, reported text [invalid-version-report](https://wordpress.org/support/topic/invalid-stripe-api-version-yith_wcstripe_api_version/), no published vendor refusal |
| Idempotency key over bound | 400 | `invalid_request_error` | — | — | Bound in [Idempotency](request-handling.md#idempotency) | rule (bound) [idempotency], decision (shape) |
| Reused key, different endpoint/parameters | 400 | `idempotency_error` | — | — | Reuse conflict | rule [idempotency], decision (status) |
| Concurrent key | 409 | `idempotency_error` | `idempotency_key_in_use` | — | “The idempotency key provided is currently being used in another request. This occurs if your integration is making duplicate requests simultaneously.” Retryable | rule [idempotency], [low-level](https://docs.stripe.com/error-low-level) |
| Unknown address/method | 404 | `invalid_request_error` | — | — | Simulator's own sentence names the simulator, `405` absent from published statuses | decision, rule (status list) [errors] |
| Failure nothing else answered | `5xx`, no body, no `Content-Type` | — | — | — | — | decision: `api_error` is a type, and no code, message or body is published for a failure of the platform (`StripeWireFaults`) |

## Client-Secret Errors

| Condition, in validation order | HTTP | Code | Param | Message | Evidence |
|---|---|---|---|---|---|
| Absent, blank, hash or list | 400 | `parameter_missing` | `client_secret` | [Missing-parameter template](#required-error-shape) | rule (required) [pi-confirm], [si-confirm](https://docs.stripe.com/api/setup_intents/confirm.md), probe (template) [r-inline-missing], decision (application) |
| Unknown/other-account/other-run intent | 404 | `resource_missing` | `intent` | [Object-specific template](#resource-and-method-errors) | probe [r-mismatched], [r-bad-si], decision (unknown/run equivalence) |
| Any non-matching PI secret, malformed included | 400 | `payment_intent_invalid_parameter` | `client_secret` | “The client_secret provided does not match the client_secret associated with the PaymentIntent.” | probe [r-wrong-secret], decision (malformed comparison) |
| Any non-matching SI secret | 400 | `setup_intent_invalid_parameter` | `client_secret` | Same sentence with `SetupIntent` | decision: no corresponding recorded refusal |

All rows use `invalid_request_error`. Refusal order/effects are in [Publishable Key](client-keys.md#publishable-key).

## Parameter and Expansion Errors

| Condition | HTTP/type | Code | Param | Message/rule | Evidence |
|---|---|---|---|---|---|
| Malformed name: `a[b`, `a]`, `]a`, `[a]`, `a[[b]`, empty name | 400 / `invalid_request_error` | — | Unreadable path, none for empty name | Reject whole form | decision |
| Conflicting shapes `x=1&x[k]=2`, `x[]=1&x[0]=2`, repeated scalar `x=1&x=2`, `x[k]=1&x[k]=2` | 400 / `invalid_request_error` | — | Unreadable path | Reject whole form | decision |
| List is nonempty scalar, gapped indexes, `01` index, non-index key, `a[][b]` | 400 / `invalid_request_error` | — | List name/path | Accepted-shape explanation | decision |
| Shape/limit violation, including automatic hash/boolean, empty/long configuration, billing/metadata bounds | 400 / `invalid_request_error` | — | Field path | Accepted-shape explanation, [input](payment-methods.md#paymentmethod-creation), [selection](payment-methods.md#payment-method-selection) | rule (shapes/bounds) [spec-2026-10-28.endive], decision (shape) |
| Resource identifier above model bound | 400 / `invalid_request_error` | — | Supplied parameter | Accepts “an identifier of at most 128 characters” | decision, [bound](request-handling.md#resource-identifiers) |
| NUL in persisted SQL text | 400 / `invalid_request_error` | — | Supplied parameter | Accepts “text without a NUL character” | decision |
| `expand` references nonexistent property | 400 / `invalid_request_error` | — | — | “This property cannot be expanded because it doesn't exist: {path}” | probe [expand-report](https://forum.adalo.com/t/stripe-subscription-component-error/56346), decision (status/type/param) |
| List expansion missing `data` | 400 / `invalid_request_error` | — | — | “This property cannot be expanded ({path}). You may want to try expanding '{suggestion}' instead.” Insert `data` at the list: `refunds.charge` → `refunds.data.charge` | probe [python-expand-report](https://github.com/stripe/stripe-python/issues/316), [node-expand-report](https://github.com/stripe/stripe-node/issues/1007), decision (status/type/param) |
| Object expands nothing | 400 / `invalid_request_error` | — | — | “This property cannot be expanded ({path}).” | probe [event-expand-report] (Events), decision (ephemeral key/status/type/param) |
| More than four properties | 400 / `invalid_request_error` | — | — | “This property cannot be expanded ({path}). Expansions have a maximum depth of four levels.” | rule (depth) [expand](https://docs.stripe.com/expand.md), decision (unpublished refusal) |

Paths in messages end at the refused property (**decision**). Reports [event-expand-report] include the list-style
`customer` suggestion and refusal of `data.object` for `data.object.customer`. Events themselves do not support expand.

## Selection Errors

All rows: HTTP `400`, type `invalid_request_error`.

| Condition | Code | Param | Message | Evidence |
|---|---|---|---|---|
| [Exclusive selectors](payment-methods.md#payment-method-selection) | `parameters_exclusive` | First named | “You may only specify one of these parameters: {param}, {other}.” | rule (exclusion/code) [allowed-selection], [codes], decision (text/param) |
| Endive explicit-list write on affected operation, any shape | `payment_method_types_no_longer_supported` | `payment_method_types` | Read-only computed list. Use allowed list or dynamic selection/exclusions | rule (400/code) [endive-selection](https://docs.stripe.com/changelog/endive/2026-09-30/removes-the-payment-method-types-parameter-from-payment-intents-and-setup-intents.md), decision (param/text), code has no error-page entry |
| Unsupported explicit-list type | — | `payment_method_types` | “The payment method type `{type}` is not supported when creating a PaymentIntent.” Also “confirming a PaymentIntent” / “creating a SetupIntent” | rule (refusal) [allowed-selection], probe (shape) [r-invalid-type] |
| Unpublished allowed/excluded enum | — | `{name}[{index}]` | “Invalid {name}[{index}]: must be one of {published values}” | probe (enum shape) [r-invalid-network], decision (indexed param) |
| Invalid `allow_redirects` enum | — | `automatic_payment_methods[allow_redirects]` | Same enum template | probe (shape) [r-invalid-network], decision |
| Missing automatic `enabled` | `parameter_missing` | `automatic_payment_methods[enabled]` | [Missing-parameter template](#required-error-shape) | rule (required) [spec-2026-10-28.endive], decision (answer) |
| Empty computed set | `payment_intent_invalid_parameter` / `setup_intent_invalid_parameter` | Parameter that emptied it | Selection leaves no usable type | decision: unconfirmable intent |
| Held type not offered, PI confirm/inline confirm | `payment_intent_incompatible_payment_method` | `payment_method` | “The PaymentMethod provided ({type}) is not allowed for this PaymentIntent. Attach a PaymentMethod of one of the following types: {offered}.” Confirm embeds stored PI, create mints none | decision, rule (code meaning) [codes] |
| Held type not offered, SI confirm | `setup_intent_invalid_parameter` | `payment_method` | Same sentence with `SetupIntent`, truncated SI, no attachment | decision, rule (code meaning) [codes] |
| Request changes selection to an incompatible set | Same PI/SI code | `payment_method` | “The PaymentMethod provided ({type}) is not allowed by the payment method types this request selects: {selected}. This PaymentIntent keeps the payment method types it had.” Or `This SetupIntent` | decision: message matches unchanged embedded object |

Code definitions: PI incompatible means “expected a payment method with different properties”, PI/SI invalid parameter
means “One or more provided parameters wasn't allowed for the given operation” (**rule**, [codes]).

## Card Creation Errors

| Condition | HTTP/type | Code | Param | Message | Evidence |
|---|---|---|---|---|---|
| Missing type/card/required card member | 400 / `invalid_request_error` | `parameter_missing` | Full path, including inline prefix | [Missing-parameter template](#required-error-shape) | rule (required) [method-create](https://docs.stripe.com/api/payment_methods/create.md), probe [r-inline-missing] |
| Unmodelled `type` | 400 / `invalid_request_error` | — | `type` | Simulator creates only card PaymentMethods | decision |
| Invalid redisplay | 400 / `invalid_request_error` | — | `allow_redisplay` | “Invalid allow_redisplay: must be one of always, limited, or unspecified” | probe (enum shape) [r-invalid-network], decision (application) |
| Token beside number/month/year/CVC | 400 / `invalid_request_error` | `parameters_exclusive` | `card[token]` | [Exclusive-parameter template](#selection-errors) | rule (union) [spec-2026-10-28.endive], decision (answer) |
| Inline data beside named method | 400 / `invalid_request_error` | `parameters_exclusive` | `payment_method` | [Exclusive-parameter template](#selection-errors) | decision |
| Unknown token | 404 / `invalid_request_error` | `resource_missing` | `card[token]` | “No such token: '{token}'”. A token that is a card number is echoed as `[redacted]` ([withholding](request-handling.md#withholding-and-write-effects)) | decision |
| Invalid number shape | 402 / `card_error` | `invalid_number` | `number` | “Your card number is invalid.” | rule (code) [codes], decision (status/text/routes) |
| Invalid Luhn | 402 / `card_error` | `incorrect_number` | `number` | “Your card number is incorrect.” | probe on Tokens [r-token-invalid], decision (PM/inline routes) |
| Non-integer month/year | 400 / `invalid_request_error` | `parameter_invalid_integer` | Full path | “Invalid integer: {value}” | rule (code: requires integer) [codes], decision (text) |
| Invalid/past month | 402 / `card_error` | `invalid_expiry_month` | `exp_month` | “Your card's expiration month is invalid.” | rule (code) [codes], [testing], decision (text/status/month attribution) |
| Invalid/past year | 402 / `card_error` | `invalid_expiry_year` | `exp_year` | “Your card's expiration year is invalid.” | probe on Tokens [r-token-year], decision (PM/inline routes) |
| Invalid CVC shape | 402 / `card_error` | `invalid_cvc` | `cvc` | “Your card's security code is invalid.” | probe on Tokens [r-token-cvc], decision (PM/inline routes) |

Published descriptions differ from some emitted sentences: `invalid_number` “The card number is invalid”,
`invalid_expiry_month` “The card's expiration month is incorrect” (**rule**, [codes]). Two-digit years `32`, `42`, `50`
were returned as `2032`, `2042`, `2050`, while `20` failed in 2025, and Tokens rejected 2013 (**probe**, [r-year], [r-token-year], [r-pk-error]).
Testing also specifies rejection of an expiry up to 50 years in the past, e.g. `95` (**rule**, [testing]).

## Confirmation Errors

| Order/condition | HTTP/type | Code | Param | Message/effect | Evidence |
|---|---|---|---|---|---|
| 1. Unknown intent | 404 / `invalid_request_error` | `resource_missing` | `intent` | [Resource template](#resource-and-method-errors) | probe [r-mismatched], [r-bad-si] |
| 2. Inline-data parameters | [Card creation errors](#card-creation-errors) | — | — | Read before terminal-state check | probe [r-inline-missing] |
| 3. Non-confirmable status | 400 / `invalid_request_error` | `payment_intent_unexpected_state` / `setup_intent_unexpected_state` | — | “The PaymentIntent's state was incompatible with the operation you were trying to perform.” Or `SetupIntent` | rule (code text) [codes], inference (status), decision (order) |
| 4. Selection parameters | [Selection errors](#selection-errors) | — | — | Unknown intent wins over endive type-list write, succeeded intent gets unexpected state | decision |
| 5. Dynamic selection needs return URL | 400 / `invalid_request_error` | — | `return_url` | “A `return_url` must be specified because this Payment Intent is configured to automatically accept the payment methods enabled in the Dashboard, some of which may require a full page redirect to succeed. If you do not want to accept redirect-based payment methods, set `automatic_payment_methods[enabled]` to `true` and `automatic_payment_methods[allow_redirects]` to `never` when creating Setup Intents and Payment Intents.” SI uses `Setup Intent` | probe (reported PI sentence only) [return-report](https://laracasts.com/discuss/channels/laravel/cashier-stripe-integration-fails-with-error-return-url-required), [return-report-2](https://github.com/Attendize/Attendize/issues/1115), decision (status/type/code/param/SI wording/configuration test) |
| 6. Method resolution/ownership | [Method errors](#resource-and-method-errors) | — | — | Stored intent unchanged | decision |
| PI create has `off_session`/`return_url` without `confirm=true`, even `off_session=false` | 400 / `invalid_request_error` | — | Parameter name | “The parameter `{name}` can only be used with `confirm=true`.” | rule (restriction) [pi-create], decision (answer) |
| Invalid PI `off_session` | 400 / `invalid_request_error` | — | `off_session` | “Invalid off_session: must be one of true, false, one_off, recurring” | rule (values) [pi-confirm], decision (answer) |
| Valid PI `off_session` | — | — | — | `true`, `one_off`, `recurring` waive URL, false/absent retain requirement | rule (true) [selection-change](https://docs.stripe.com/changelog/2023-08-16/automatic-payment-methods.md), inference (one_off/recurring) |
| PI confirm missing method | 400 / `invalid_request_error` | `payment_intent_unexpected_state` | — | “You cannot confirm this PaymentIntent because it's missing a payment method. You can either update the PaymentIntent with a payment method and then confirm it again, or confirm it again directly with a payment method or ConfirmationToken.” Embed unchanged PI | probe [r-missing-pm] |
| PI inline create-confirm / SI confirm missing method | 400 / `invalid_request_error` | `parameter_missing` | `payment_method` | [Missing-parameter template](#required-error-shape) | decision: no created PI to embed, no recorded SI missing-method answer |

## Resource and Method Errors

Unknown resources use `resource_missing`, `invalid_request_error`. Same template for every permitted key kind. The published code covers missing/invalid ids and ids of the wrong resource kind (**rule**, [codes]).

| Resource | HTTP | Param | Message | Evidence |
|---|---|---|---|---|
| PI | 404 | `intent`, `payment_intent` for refund | “No such payment_intent: '{id}'” | probe [r-mismatched], decision (refund param) |
| SI | 404 | `intent` | “No such setupintent: '{id}'” | probe [r-bad-si] |
| PM confirm / PI inline confirm | 400 | `payment_method` | “No such PaymentMethod: '{id}'; It's possible this PaymentMethod exists on one of your connected accounts, in which case you should retry this request on that connected account. Learn more at https://stripe.com/docs/connect/authentication” | probe [r-unknown-pm], [r-unknown-si] |
| PM lookup/detach | 404 | `payment_method` | Same PM template | inference from lookup status, decision (unrecorded routes) |
| Customer | 404 | `customer` | “No such customer: '{id}'” | probe [customer-error-report](https://github.com/stripe/stripe-go/issues/1338), inference (other customer routes) |
| Charge | 404 | `charge` | “No such charge: '{id}'” | decision: same per-object form, no charge-error recording |

Echoed ids follow [withholding](request-handling.md#withholding-and-write-effects).

| Existing-resource refusal | HTTP/type | Code | Param | Message/effect | Evidence |
|---|---|---|---|---|---|
| Deleted customer update/delete/attachment | 400 / `invalid_request_error` | — | `customer` | No further operation, no new write | rule [customer-delete](https://docs.stripe.com/api/customers/delete), decision (shape) |
| Detached method on confirm/inline confirm | 400 / `invalid_request_error` | — | `payment_method` | Permanent detachment, no payment/reattachment | rule [method-detach], decision (answer) |
| Repeated detach / never-attached method | 400 / `invalid_request_error` | — | `payment_method` | No remaining or prior attachment to detach | rule (permanence) [method-detach], decision (refusal) |
| PI method belongs to another customer, or attached method but no PI customer | 400 / `invalid_request_error` | — | `payment_method` | “Payment methods attached to other Customers cannot be used with this PaymentIntent.” Include published same-customer requirement and reason, no charge | rule [pi-create], [pi-confirm], [spec-2026-10-28.endive], decision (shape) |
| SI method belongs to another customer | 400 / `invalid_request_error` | — | `payment_method` | “Payment methods attached to other Customers cannot be used with this SetupIntent.” | rule [si-object], decision (shape) |
| Attached method but no SI customer | 400 / `invalid_request_error` | — | `payment_method` | Same SI sentence and reason | inference from SI/PI customer requirements [si-object], [pi-create] |

## Capture and Refund Errors

All failures use `invalid_request_error`, HTTP `400` unless specified.

| Condition | Code | Param | Message/rule | Evidence |
|---|---|---|---|---|
| Capture already closed/cancelled | `payment_intent_unexpected_state` | — | Unless idempotent replay | decision, inference (status) [codes] |
| Expired capture window | `charge_expired_for_capture` | — | “The charge can't be captured because the authorization has expired.” | rule [pi-capture](https://docs.stripe.com/api/payment_intents/capture), [codes], inference (status) |
| Capture above capturable | `amount_too_large` | `amount_to_capture` | Above authorized remainder: “The amount to capture is above the amount this PaymentIntent can capture.” | decision (code, sentence), inference (status) [codes] |
| Amount longer than 18 digits: PI create `amount`, capture `amount_to_capture`, refund `amount` | `amount_too_large` | Sent parameter | On PI create and refund, Stripe's description of the code: “The specified amount is greater than the maximum amount allowed. Use a lower amount and try again.” On capture, the capture-above-capturable sentence. Stripe publishes no `message` for this code, only that description, the same for every endpoint | simulator decision (sentence), decision (the 18-digit bound: the JSON reader's), rule (description) [codes] |
| Non-positive/non-integer PI create `amount`, or capture `amount_to_capture` (including a resolved zero) | `invalid_charge_amount` | Sent parameter | Same sentence as the refund row | rule [codes], decision (application) |
| 51st non-final capture | — | `final_capture` | Non-final capture limit exceeded | rule (limit) [multicapture](https://docs.stripe.com/payments/multicapture), decision (shape) |
| Refund both targets | — | `charge` | Specify one target | decision |
| Refund neither target | `parameter_missing` | `payment_intent` | [Missing-parameter template](#required-error-shape) | rule (target) [refund-create], decision (answer) |
| Unknown refund target | [Resource errors](#resource-and-method-errors) | — | HTTP 404 | decision/inference there |
| Failed Charge refund | — | `charge` | Failed charge holds no funds | decision |
| Nothing captured | `payment_intent_unexpected_state` | — | No captured funds | decision |
| Fully refunded or above remaining refund | `charge_already_refunded` | — | No more refundable amount | rule (full refund) [refund-create], decision (over-remainder code) |
| Non-positive/non-integer refund amount | `invalid_charge_amount` | `amount` | “The specified amount is invalid. The charge amount must be a positive integer in the smallest currency unit.” | rule [codes], inference (status) |
| Unknown cancellation/refund reason | — | Reason field | No published code, accepted enums in [PI](payment-lifecycle.md#paymentintents)/[Refund](payment-lifecycle.md#refunds) | decision |

Published `charge_already_captured`, `amount_too_small`, `amount_too_large` use `invalid_request_error`/400 by
**inference** from [errors]/[codes]. The last one's description names “the maximum amount allowed”, and no page that
gives a maximum names the code. Those pages disagree (**rule**): PI create's `amount` “supports up to eight digits”
[pi-create], while [currencies](https://docs.stripe.com/currencies) gives “12 digits for most card payments”. Disputed
refunds publish `refund_disputed_payment` (**rule**, [refund-create]), but disputes are
[outside this model](README.md#what-still-cannot-be-trusted-here).

## Issuer Errors

All emitted rows are `402`, `card_error`. `doc_url` follows the [common rule](#required-error-shape).

| Outcome | Code | Decline code | Param | Message | Evidence |
|---|---|---|---|---|---|
| Generic decline, lost/stolen/velocity | `card_declined` | [Card-specific mapping](test-data.md#test-cards) | — | “Your card was declined.” | rule (status/type) [save-reuse], probe (generic text) [r-decline-pi], decision (same text for lost/stolen/velocity) |
| Insufficient funds | `card_declined` | `insufficient_funds` | — | “Your card has insufficient funds.” | probe [r-decline-pi], [r-decline-si] |
| Expired | `expired_card` | — | — | “Your card has expired.” | rule (code/status/type) [codes], decision (text) |
| Incorrect CVC | `incorrect_cvc` | — | `cvc` | “Your card's security code is incorrect.” | example (param) [declines], rule (code/status/type) [incorrect-cvc](https://docs.stripe.com/error-codes#incorrect-cvc), decision (text) |
| Processing failure | `processing_error` | — | — | “An error occurred while processing your card. Try again in a little bit.” | rule [codes], decision (text) |
| Explicit authentication-required scenario | `authentication_required` | `authentication_not_handled` | — | “The payment requires authentication to proceed. If your customer is off session, notify your customer to return to your application and complete the payment.” (`StripeDecline.AUTHENTICATION_REQUIRED`). No rule gives a `message`. Stripe's one example for this pairing [without-auth] is for the `error_on_requires_action` flow, with another sentence: “This payment required an authentication action to complete, but `error_on_requires_action` was set. …”. Full PI error has `requires_payment_method`, matching last error | simulator decision (text: the description's first two of three sentences [authentication-required](https://docs.stripe.com/error-codes#authentication-required)), example (`error_on_requires_action` flow only) [without-auth], rule (code) [authentication-required](https://docs.stripe.com/error-codes#authentication-required), rule (status) [save-reuse] |

| Distinction | Contract | Evidence |
|---|---|---|
| Code descriptions | `card_declined`: declined card includes decline reason. `authentication_required`: customer must return to authenticate | rule [codes] |
| Insufficient funds | Both an error-code name and decline-code name. Card uses the pairing above | rule [codes], [declines] |
| Authentication required | Both an error-code name and a decline-code name. Emitted pairing above is separate | rule [codes], [declines], example [without-auth] |
| Currency | `currency_not_supported` is a decline code, not an unsupported-currency error code. `payment_method_currency_mismatch` is the error for mismatched method currency. Neither is a scenario outcome here | rule [codes], [declines], decision |
| Retry advice | Published next steps distinguish retryable `issuer_not_available` from final `lost_card`. Simulator leaves `retryWithAnotherSource` unpopulated | rule [declines], decision |
| Failed charge | `status=failed`, `paid=false`, issuer-declined `outcome`. Preserve each charge's failure reason across retries. Network status, risk level, seller message are representative, not established by a Charge-retrieve recording | decision |

[allowed-selection]: https://docs.stripe.com/changelog/dahlia/2026-07-29/allowed-payment-method-types-parameter.md
[codes]: https://docs.stripe.com/error-codes
[declines]: https://docs.stripe.com/declines/codes
[errors]: https://docs.stripe.com/api/errors
[event-expand-report]: https://groups.google.com/a/lists.stripe.com/g/api-discuss/c/GN--PqYSzQs
[idempotency]: https://docs.stripe.com/api/idempotent_requests
[method-detach]: https://docs.stripe.com/api/payment_methods/detach
[pi-confirm]: https://docs.stripe.com/api/payment_intents/confirm.md
[pi-create]: https://docs.stripe.com/api/payment_intents/create
[r-bad-si]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPApplePayContextFunctionalTest/testBadSetupIntentClientSecretErrors/0002_get_v1_setup_intents_seti_bad.tail
[r-checkout-decline]: ../../../src/test/resources/stripe-ios-recorded-traffic/CheckoutConfirmationFunctionalTests/testconfirmwithdeclinedcardallowsretrywithvalidcard/0004_post_v1_checkout_client_cs_test_a16zwjB2W92T7K1rsfTdZFaTuVGUvRcAogIlG1J7DdFWdtj51dqYfmml1X_confirm.tail
[r-decline-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0002_post_v1_payment_intents_pi_3RW1OTFY0qyl6XeW1v2ixP94_confirm.tail
[r-decline-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmsavedinsufficientfundscard/0006_post_v1_setup_intents_seti_1RW1OVFY0qyl6XeWTBEXiXIe_confirm.tail
[r-inline-missing]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[r-invalid-network]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentIntentFunctionalTest/testConfirmCardWithInvalidNetworkParam/0001_post_v1_payment_intents_pi_3SHqvRFY0qyl6XeW0YHitP0Y_confirm.tail
[r-invalid-type]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/PaymentSheetLoaderTest/testPaymentSheetLoadDeferredIntentFails/0000_get_v1_elements_sessions.tail
[r-mismatched]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testRetrieveMismatchedPublishableKey/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail
[r-missing-pm]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail
[r-pk-error]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/StripeAPIBridgeNetworkTests/testPKPaymentError/0000_post_v1_tokens.tail
[r-token-cvc]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testInvalidCVC/0000_post_v1_tokens.tail
[r-token-invalid]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCardTokenCreationWithInvalidParams/0000_post_v1_tokens.tail
[r-token-year]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPCardFunctionalTest/testCardTokenCreationWithExpiredCard/0000_post_v1_tokens.tail
[r-unknown-pm]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmpaymentintentsavedpmsendsanalytic/0000_post_v1_payment_intents_pi_3P20wFFY0qyl6XeW0dSOQ6W7_confirm.tail
[r-unknown-si]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic/STPPaymentHandlerFunctionalTests/testconfirmsetupintentsavedpmsendsanalytic/0000_post_v1_setup_intents_seti_1P1xLBFY0qyl6XeWc7c2LrMK_confirm.tail
[r-wrong-secret]: ../../../src/test/resources/stripe-ios-recorded-traffic/STPPaymentIntentFunctionalTest/testRetrieveWithWrongSecret/0000_get_v1_payment_intents_pi_1GGCGfFY0qyl6XeWbSAsh2hn.tail
[r-year]: ../../../src/test/resources/stripe-ios-recorded-traffic/StripeAPIBridgeNetworkTests/testCreatePaymentMethod/0000_post_v1_payment_methods.tail
[recordings]: https://github.com/stripe/stripe-ios/tree/master/StripePayments/StripePaymentsTestUtils/Resources/recorded_network_traffic
[refund-create]: https://docs.stripe.com/api/refunds/create
[save-reuse]: https://docs.stripe.com/payments/save-and-reuse
[si-object]: https://docs.stripe.com/api/setup_intents/object
[spec-2026-10-28.endive]: https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json
[testing]: https://docs.stripe.com/testing.md
[without-auth]: https://docs.stripe.com/payments/without-card-authentication
