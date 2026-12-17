# Tranzila 3-D Secure over the API

3-D Secure on `POST /v1/transaction/credit_card/create`, the simulator's challenge page, and
`POST /v1/transaction/credit_card/3ds/complete`. The Hosted Fields flow over the same challenge:
[hosted-fields.md](hosted-fields.md#3-d-secure).

## Create with 3-D Secure

Create with `activate_3ds: "Y"` and `3ds_settings` (`browser`, `force_txn_on_3ds_fail` default `N`, `force_challenge`
`0`/`1`, `auth_3ds_redirect`) (published schema). Three published outcomes ("3DS Process"): authorised frictionlessly
with 3DS statuses; not authorised, which ends the flow unless `force_txn_on_3ds_fail` is `Y`; or a challenge at
`challengeUrl`, whose result "would be redirected to the address … `uth_3ds_redirect` object, `url` attribute".

| Outcome       | Simulator                                                                                                                       |
|---------------|---------------------------------------------------------------------------------------------------------------------------------|
| frictionless  | the normal create answer plus `t3ds_data`, placed before `original_request`                                                      |
| failed        | `200`, `error_code` `900` (or the 3DS code a scenario names), the decline envelope ([Response Codes](card-api.md#response-codes)) and a transaction recorded with that code; with `force_txn_on_3ds_fail` `Y`, the normal create answer without 3-D Secure |
| challenge     | `200`, `{"error_code": 0, "message": "success", "challengeUrl": "…", "track_id": "…"}`; `challengeUrl` names this simulator's challenge page; no transaction yet |

- 3-D Secure authenticates the card holder of a `debit` or a `verify` (`2` or `5`); `activate_3ds` `Y` on a `force`,
  `reversal`, `credit` or `cancel` is refused `20004` (simulator decision: those act on a transaction already made).
- `3ds_settings` is read as the schema types it: `browser` members of the published names and types (`java_enabled`
  `0`/`1`, `color_depth` of its enum, `screen_height`/`screen_width` not negative, `time_zone` an integer, the rest
  strings), `force_txn_on_3ds_fail` `Y`/`N`, `force_challenge` `0`/`1` as integers; anything else is refused `20004`,
  also when `activate_3ds` is not `Y`. `activate_3ds` other than the string `Y` or `N` is refused `20004`.
- `t3ds_data` (simulator decision, the published example's values): `version` `1.0`, `statusCode` `YA`,
  `statusMessage` `Authenticated successfully.`, `eci` `05`; `xid` and `cavv` are 20 bytes drawn for each answer,
  base64, never stored and withheld from the trail and the idempotency inspector, as `challengeUrl` is.
- Simulator decision: the challenge answer's shape is unpublished (no `200` schema for create); the two names are the
  prose's `challengeUrl` and the complete body's `track_id`. `track_id` is `3ds_` and 40 lowercase hex digits.

Redirect after the challenge (simulator decision on [Vendor Contradictions](vendor-contradictions.md)):

- A top-level `auth_3ds_redirect` `{url, params}`, as the complete example's `original_request` carries it, is admitted
  on create and supplies the URL (an absolute `http` or `https` address) and params.
- `3ds_settings.auth_3ds_redirect`, an array of `{key, value}` with no URL, supplies params after them; a key both name
  keeps the top-level value.
- With no URL, the browser is not redirected and the result reaches the client only through complete.

## Challenge Page

Simulator decision; Tranzila publishes only that the browser opens `challengeUrl`.

| Route                                     | What it does                                                                                   |
|-------------------------------------------|------------------------------------------------------------------------------------------------|
| `GET /tranzila/3ds/challenge/{track_id}`  | the amount, the card's type and last four, and a field for the code; framable, so no `frame-ancestors` |
| `POST /tranzila/3ds/challenge/{track_id}` | `code` `555` passes, any other code fails, once; then the browser is `POST`ed to `auth_3ds_redirect.url` with the params and `track_id` (a param named `track_id` is not echoed), by the payment page's auto-submitting form; with no URL the page says whether the card holder was authenticated |

A challenge answered once answers `410`; one this simulator does not hold `404`.

## Complete

`POST /v1/transaction/credit_card/3ds/complete`, `{track_id, terminal_name}` (published schema), both required strings,
nothing else; authenticated as create. Answers the published example's shape: `transaction_result` with string values
(`transaction_id: "372803"`, `card_type: "2"`, `expiry_month: "09"`, `expiry_year: "25"`, `payment_plan: "1"`),
`amount` a number, `card_mask` with `*`, `message` `Success`, `t3ds_data` `{version, statusCode, statusMessage, xid,
cavv, eci}`, and `original_request` as create sent it, card masked and `cvv` `***`.

| Complete of                                        | Answer                                                                   |
|----------------------------------------------------|--------------------------------------------------------------------------|
| a challenge the payer passed                       | the transaction made now, under the run's scenario rules for its `debit` or `verify`; the complete shape with `t3ds_data`, or the decline envelope |
| a challenge the payer failed                       | `900` and the decline envelope, the transaction recorded `900`; with `force_txn_on_3ds_fail` `Y`, the transaction made as passed, answered without `t3ds_data` |
| a challenge the payer has not answered             | `900` `{"error_code":900,"message":"Transaction failed during 3D Secure validation"}`; the challenge stays open |
| a challenge already completed, an unknown `track_id`, a challenge of another terminal or of the Hosted Fields | `900`, as above                                           |
| a challenge whose `DCdisable` an approved transaction took meanwhile | the duplicate answer ([Duplicates and DCdisable](duplicates-and-handshake.md#duplicates-and-dcdisable)), naming that transaction |

- A J5 completed from a challenge is held `tranzila.j5-validity` from its completion.
- The idempotency inspector keeps `track_id` as a duplicate-detection key: the completion that ran, and each later one
  refused `900`, on the API and on the Hosted Fields alike, each with the answer its client received.
- A complete retried after its first answer was lost (a fault after the transaction was made) is answered `900` as
  completed, so `900` does not mean nothing was charged: the [lookups](lookups.md) read whether the transaction was
  made.
- The transaction a completion makes carries the `items` and `user_defined_fields` the create sent, read back from its
  `original_request`, so the lookups answer them as for any create; its `xid`, `cavv` and `eci` there are empty,
  because `xid` and `cavv` are never stored.
- A challenge keeps the create's `original_request`, `card_holder_id` included, and for the Hosted Fields the charge's
  `user_form_data`, until it is completed or its test run is reset. Neither is shown on the challenge's own state; the
  trail and the idempotency inspector withhold `card_holder_id`, the values of identity-named `user_defined_fields` and
  the identity keys of `user_form_data` wherever an answer carries them.

## Test Cards and Scenario Rules

| Card               | Published outcome                  |
|--------------------|------------------------------------|
| `4907639999909022` | frictionless success               |
| `4907639999990022` | frictionless fail                  |
| `4918914107195005` | challenge; enter `555` to pass     |

Which card takes which outcome:

1. A published test card (`PB/hosted-fields`, "Test Credit Card Numbers for 3DS"), by the number sent, or for a token
   by the published card it was minted for. That card is recorded when the token is minted on the API, the payment
   page or the Hosted Fields, never read from its mask, so a token of another card masked alike is not one.
2. A row recorded before migration V91 is classified by its mask: a transaction or challenge whose mask is a published
   card's first six and last four reads as that card, also when it only looks like one; and a page or transaction
   carrying `published-9022`'s token as `4907639999909022`.
3. Otherwise the run's scenario on the operation `3ds`: a failure code of the 3DS table (`900`–`928`, `930`) fails the
   authentication with that code; a success or no rule leaves it to `force_challenge`, `1` challenging and `0` passing
   frictionlessly.

Scenario vocabulary:

- The 3DS codes are declared for `3ds` alone and the processor declines for the transaction types alone. A rule naming
  an operation and a code of the other table is refused `422`.
- A rule naming no operation fails only the operations whose table holds its code: `004` passes the `3ds` step and
  declines the `debit` or `verify`; `913` fails the `3ds` step and not the charge `force_txn_on_3ds_fail` `Y` lets
  through.
- When `force_txn_on_3ds_fail` `Y` lets a failed authentication through, the answer names the rule that decided the
  transaction's own operation if one did, and the `3ds` rule otherwise; a trail row names one rule.
