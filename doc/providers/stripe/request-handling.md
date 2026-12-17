# Stripe Request Handling

## Validation Order

Authentication → version → form → client-secret validation → idempotency claim, on every route; a version refusal claims no key (**decision**).

## Form Grammar

Examples: curl repeats `expand[]=customer`; Java numbers `expand[0]=customer`, sends an empty list as `expand=`, and
leaves query brackets unescaped (**example**, [expand](https://docs.stripe.com/expand.md), [java-form]). Stripe publishes no complete grammar or malformed-form rule.

| Input | Reading | Evidence/reason |
|---|---|---|
| `amount`, `metadata[order_id]`, `card[exp][month]`, `expand[]` | Word followed by bracketed keys | decision: sample shapes |
| Repeated `name[]=v` | Append in sent order | decision |
| `name[0]=v` | Hash key `0`; numeric keys become indexes only when a list is requested | decision: `metadata[0]` can be a hash key |
| List reader | Repeated `[]` or exactly indexes `0`…`n-1`, read in index order; absent or empty `name=` means no elements | decision: equivalent client encodings |
| List of hashes | `name[0][key]`; `a[][b]` is unreadable | decision: no element identified |
| Scalar reader | Plain name only; hash/list means absent | decision |
| Body and query | Both decoded at the form step of the [validation order](#validation-order) | decision; [replay](#idempotency) |
| Trail names | Original spelling retained, subject to [withholding](#withholding-and-write-effects) | decision |
| Query brackets | Unescaped `[` and `]` accepted | example [java-form]; decision |
| Malformed names, duplicate scalars, conflicting shapes or non-list input | [Encoding errors](errors.md#parameter-and-expansion-errors) | decision |

## Resource Identifiers

| Resource/value | Simulator shape or bound | Evidence |
|---|---|---|
| Customer, PaymentIntent, SetupIntent, Charge, Refund id | `cus_sim_`, `pi_sim_`, `seti_sim_`, `ch_sim_`, `re_sim_` + 16 hexadecimal characters | decision |
| PaymentMethod id | `pm_sim_` + 20 hexadecimal characters | decision; copying [probe R-attached][r-attached] |
| Ephemeral key id | `ephkey_sim_` + 16 hexadecimal characters; never the secret's `ek_sim_` stem | example [ephemeral-object]; decision (marking, width/alphabet) |
| Ephemeral secret | Opaque `ek_sim_` + 32 hexadecimal characters, drawn independently of its id; not `{id}_secret_{random}` | example [ephemeral-object], [android-sdk](https://github.com/stripe/stripe-android); decision (shape) |
| Intent `client_secret` | `{intent id}_secret_` + 32 hexadecimal characters | decision |
| Event id | `evt_` + 24 hexadecimal characters; a duplicate-event control reuses an id | decision |
| Accepted `customer` / `payment_method` ids | At most 128 code points, including fixtures. Narrower than the generic 5000-character string bound in [spec-2026-10-28.endive](https://raw.githubusercontent.com/stripe/openapi/51610f5f061c9723730582a7638b8cc0e646640d/latest/openapi.spec3.json) | decision |
| Fixture Customer id | Refuse prefixes `pi_sim_`, `re_sim_`, `seti_sim_`, `ch_sim_`, `ephkey_sim_`; allow `cus_sim_` | decision: resource kinds must remain distinct |
| Fixture PaymentMethod id | Refuse prefixes `pi_sim_`, `re_sim_`, `cus_sim_`, `seti_sim_`, `ch_sim_`, `ephkey_sim_` | decision: resource kinds must remain distinct |
| Fixtures | Require an account matching `merchantId`; a fixture cannot reuse an id already held by a PaymentMethod (`422`, `providerIds.paymentMethodId`) | decision |

## Withholding and Write Effects

| Surface/effect | Contract | Evidence |
|---|---|---|
| Card input | Discard `number` and `cvc` after validation; retain card facts such as `last4` | rule [testing](https://docs.stripe.com/testing.md) (PCI); decision |
| Free text | Store and echo `metadata` / `billing_details` through API answers, reads and API replay, even if it passes Luhn | decision: an order number can pass Luhn; no published refusal |
| Observational records/display | In request/response trail, keyed-exchange answers, webhook history/attempts, control reads, UI and reproduction evidence, withhold keys containing `card` then `number`/`cvc`, and any 12–19-digit Luhn-valid run in a name/value, ignoring spaces/dashes | decision |
| Secrets | Withhold `client_secret` / `secret` at any depth in audit/keyed-exchange answers and UI; request trail names the account | decision: the secret opens the resource |
| Webhook bytes | Apply the card floor before storing, signing and delivery; retries reuse those bytes and sign afresh. Flattened history also withholds `data.object.client_secret`; it is not the signed body | decision; rule (signature input) [webhooks](https://docs.stripe.com/webhooks) |
| Run bundle | Configuration and fixtures only, not API-created methods; reproduction evidence uses withheld records | decision |
| Parameter comparison | Store a keyed fingerprint, not raw parameters, in keyed exchanges | decision |
| Persisted text | No NUL; [400 refusal](errors.md#parameter-and-expansion-errors) before effects. Ignored parameters are not stored | decision |
| Looked-up text | An id only looked up, or an API key, holding a NUL names nothing: answered as one nobody created (`resource_missing`, an empty list, `401`). An id the request also stores gets the Persisted text 400 | decision |
| Commit | Intent change, minted method, charge/ledger, scenario step and scheduled event form one unit; failed write discards it; delivery follows commit | decision |
| Preempt | Keep the scenario transition for then-success presets, with no method, monetary effect or idempotent answer; explicitly discarding the unit also rolls back its story | decision |

## Idempotency

| Rule | Simulator contract | Evidence |
|---|---|---|
| Scope | Account-wide across secret and publishable keys, with the same compared parameters | rule [idempotency]: “A key is scoped to an account” |
| Header | POST-only `Idempotency-Key`, at most 255 characters; UUID v4 suggested; GET/DELETE ignore it | rule [idempotency] |
| Cached answer | Original HTTP status/body, success or failure including `500`; expansion and version transformation precede storage; [publishable reduction](client-keys.md#publishable-key) still applies on replay | rule [idempotency]; decision (render order) |
| Replay header | `Idempotent-Replayed: true` | rule [low-level] |
| iOS requests | SDK sends no `Idempotency-Key`; the recorded `idempotency-key` is a response header | probe [r-valid-pi], [r-valid-si]; example [ios-sdk](https://github.com/stripe/stripe-ios) |
| Lifetime | 24-hour window; a pruned key starts a new request | rule [idempotency] |
| Comparison | Endpoint plus decoded path/value parameters; name order ignored; repeated `[]` equals indexed list; element order remains significant | decision: encoding is not a parameter |
| Pre-execution refusal | Form/version/key/client-secret errors, PI/SI/PM create refusals and a confirm's own parameter errors are not cached | rule [idempotency], [low-level]; decision (boundary) |
| Executed refusal | Confirm refusals about state, unknown/detached/other-customer method or incompatible type are stored; declined state changes also replay | decision; rule (executed failure caching) [idempotency] |
| Lookup before key | Publishable intent missing from this account/run gives its resource error before conflict with an existing key; existing answer remains replayable | decision |
| Wrong parameters / concurrency / long key | Reuse with another endpoint or parameters is `400` `idempotency_error`; all three: [idempotency errors](errors.md#authentication-and-version-errors) | rule/decision there |
| `Stripe-Should-Retry` | Stripe: true/false or absent when unknown; not emitted by simulator | rule [low-level]; decision |

## Rows Stored by Older Builds

How rows written before a field or rule existed are read (**decision** throughout).

| Stored row | Reading | Reason |
|---|---|---|
| Account without `publishableKey` | Has none | — |
| Account without a stored API version | Answered at the [account default](api-versions.md#answered-versions) | — |
| Ephemeral key, Customer, PM, SI or Charge with an invalid stem (secret stem for an ephemeral id, ephemeral-id stem for the others) | Removed, not renamed; lookups use id/secret without parsing the id | A renamed short-lived id was never handed to its client |
| Selection | PI keeps `["card"]`, SI `["card", "paypal"]`; both read as dynamic | Preserve their answered lists |
| PM without creation attributes | Brand as its sole network; empty metadata | — |
| PI confirmed without a stored charge | `latest_charge=null`; the latest recoverable old failed charge gets its intent's reason; unrecoverable older failures keep null | — |
| Card behaviour | Known copies recover it from `copied_from`; older PAN-free raw cards/fixtures under ordinary ids have none, because last4 cannot identify a card; held methods named by published decline ids keep their id's outcome | — |

[ephemeral-object]: https://docs.stripe.com/api/ephemeral_keys/object
[idempotency]: https://docs.stripe.com/api/idempotent_requests
[java-form]: https://github.com/stripe/stripe-java/blob/v33.4.2/src/main/java/com/stripe/net/FormEncoder.java
[low-level]: https://docs.stripe.com/error-low-level
[r-attached]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testPaymentSheetLoadAndConfirmWithPaymentIntentAttachedPaymentMethod/0002_post_v1_payment_intents_pi_3RW1PFFY0qyl6XeW1c5Mc41w_confirm.tail
[r-valid-pi]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmvalidsavedcard/0002_get_v1_payment_intents_pi_3RyFvBFY0qyl6XeW1nCMOTKN.tail
[r-valid-si]: ../../../src/test/resources/stripe-ios-recorded-traffic/PaymentSheetAPITest/testDeferredConfirmvalidsavedcard/0012_post_v1_setup_intents_seti_1RyFvFFY0qyl6XeWN8iE5v5p_confirm.tail
