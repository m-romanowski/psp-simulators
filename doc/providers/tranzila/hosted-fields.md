# Tranzila Hosted Fields

The simulator serves its own implementation of the documented `TzlaHostedFields` API, never Tranzila's script. Every
charge needs a `thtk` ([Handshake V2](duplicates-and-handshake.md#handshake-v2)).

## Served Routes

| Served                                              | What                                                                                         |
|-----------------------------------------------------|----------------------------------------------------------------------------------------------|
| `GET /tranzila/hf/assets/js/thostedf.js`            | `TzlaHostedFields.create({sandbox, fields, styles})`, `fields.onEvent`, `fields.charge(params, callback)`; `text/javascript`, `Cache-Control: no-cache`; the frames' addresses are taken from the address the script was loaded from |
| `GET /tranzila/hf/assets/js/hfields_depend/genfield.php` | a field frame: `field_name` `credit_card_number`, `cvv`, `expiry`, `card_holder_id_number` (vendor script field ids), `instance_identifier`, `placeholder`; `expiry` with `version` `2` is a month and a year list |
| `GET /tranzila/hf/assets/js/hfields_depend/controlfields.html` | the hidden frame the charge is posted from                                         |
| `POST /tranzila/hf/process/ajax_process_transaction` | the charge; form-encoded, as the vendor script posts it                                     |

## Frames

Simulator decisions:

- A field frame shares what the payer types only with frames of its own origin, and the merchant's page receives events
  and the charge answer, never a card field.
- A frame names no `frame-ancestors`, because any merchant page frames it; its policy otherwise admits its one inline
  script by hash, and the hidden frame also `connect-src 'self'`.
- The hidden frame answers a charge only to the page that framed it, at that page's origin. A page whose origin is
  opaque (`"null"`) is answered nothing, since a frame cannot address an answer to it.
- A charge the hidden frame refuses before posting calls back `err` with the vendor script's codes
  (`terminal_name_invalid`, `credit_card_number_invalid`, `expiry_invalid`, `cvv_invalid`,
  `card_holder_id_number_invalid`) and the simulator's own messages.
- As the vendor script does, a server answer reaches the callback with `err` `false`, and an answer that is not `2xx`
  or not JSON as `err` `{error:"network_error", error_description}` with no response.

## Field Behaviour

The fields as the vendor script types them:

- Card number: digits only, grouped as its card type is (4-6-5 for `ae`, 4-6-4 for `diners`, fours otherwise) and cut
  at that type's longest length.
- Expiry: digits only, shown `MM/YY`; valid until its month ends.
- CVV: up to four digits.
- ID: up to nine digits, shown padded with leading zeros to nine when the payer leaves the field, posted as typed.
- Card type: tried against `ae`, `diners`, `mc`, `visa` and `isracard` in that order, each with the number padded with
  `1`s to that type's length; the first that fits is its type, unless the number is 8–10 digits that fail that type's
  own check and pass the Isracard check (weighted sum a multiple of 11), which makes it `isracard`. An empty number or
  one fitting none is `unknown`. `cardTypeChange` is sent whenever the type changes.
- Validity: a number is valid when its length is one of its type's and it passes its type's check (Luhn, which the
  vendor script also passes for any 8 or 9 digits, or the Isracard check); the hidden frame posts what the server
  accepts ([Errors](#errors)).
- `styles` is applied as a stylesheet in each field frame, every key a selector (`input`, `input:focus`,
  `::placeholder`, `.hosted-fields-invalid`); the `hosted-fields-valid` / `hosted-fields-invalid` classes are set on the
  input in the frame as well as on the merchant's container.

## Events

- Published rule: `ready`, `validityChange`, `cardTypeChange`, `focus`, `blur`, `submit`; CSS classes
  `hosted-fields-invalid`, `hosted-fields-valid`. `validityChange` carries `field` and `isValid`.
- Vendor script: messages between page and frames are JSON strings. The script adds `empty` and `notEmpty` when a field
  empties or fills, sends `inputSubmitRequest` on Enter, names `cardType` `ae`, `diners`, `mc`, `visa`, `isracard` or
  `unknown`, and passes any other type a frame sends to `onEvent` as `{type, field, timestamp}`.
- The simulator does the same, and on Enter sends both `inputSubmitRequest` and `submit`
  ([Vendor Contradictions](vendor-contradictions.md)).

## Charge

`charge` keys (published rule, "Request Keys"): mandatory `terminal_name`, `thtk`, `amount` ("In currency");
`tran_mode` `A` (default), `V`, `N`; `currency_code` `ILS` (default), `USD`, `EUR`; `tokenize`; `expiry_month`,
`expiry_year` (`YYYY`) when the expiry field is not used; `force_txn_on_3ds_fail` (default `Y` here, `N` in the 3DS
schema), `force_challenge`; `notify_url`, `pdesc`, `json_purchase_data`. Simulator decision: `payment_plan` other than
`1` asks for instalments, which are not served, and is refused with the table's `10007` INVALID PAYMENT PLAN.

- The charge is the API's: `A` a `debit`, `V` a `verify` `5`, `N` a `verify` `2`, with the API's transaction rows,
  scenario rules, `DCdisable` (a charge key, echoed in `user_form_data`) and duplicate answer (the original
  transaction). An approved charge renews the `thtk` for 20 minutes.
- The typed card (simulator decision): a number naming a payment-method fixture of the run, by last four and card
  type, is charged as that fixture's token; any other number passing Luhn is charged as a new card under a new token.
  Only the last four, the card type and, for a published 3-D Secure test card, which of them it is are kept, so
  `card_mask` is `*` for every digit but the last four, unlike the published example. A number only the Isracard check
  accepts is typed Isracard (`5`) whatever its prefix. The number, the CVV and the ID are never stored, answered or
  written to the trail.

## Response

Published example ("Response Examples", "Regular Transaction"), in full, key order as published, which
`response_hash` depends on:

```json
{
  "errors": null,
  "transaction_response": {
    "success": true,
    "error": null,
    "processor_response_code": "000",
    "transaction_id": "97588",
    "auth_number": "0000000",
    "amount": "10.00",
    "currency_code": 1,
    "credit_card_last_4_digits": "2312",
    "expiry_month": "12",
    "expiry_year": "26",
    "user_form_data": {
      "response_language": "",
      "contact": "john.doe@example.com",
      "company": "Example Corp",
      "business_id": "515123456",
      "json_purchase_data": "",
      "force_challenge": "0",
      "force_txn_on_3ds_fail": "N",
      "expiry": "",
      "notify_url": "",
      "shopify_id": "",
      "DCdisable": "",
      "requested_by_user": "merchant_user",
      "card_holder_id_number": ""
    },
    "card_type": "5",
    "card_mask": "458059****2312",
    "card_locality": "domestic",
    "txn_type": "debit",
    "tranmode": "A",
    "card_type_name": "Isracard",
    "cvv_status": "3",
    "id_status": "0",
    "card_issuer": "1",
    "token": "me4b50240d8c6222312",
    "payment_plan": 1,
    "total_installments_number": null
  },
  "response_hash": "7d7dfdbbd6e863ebb8b68c74a6080cdd26bbac4b39fe01a0aa3839ee6c63d217"
}
```

- `transaction_id`, `amount` and `card_type` are strings and `currency_code` is numeric, unlike the API. `amount` is
  written with two decimals, as every published example writes it.
- Simulator decisions: `token` is answered and kept only when `tokenize` is `true`; a charge without it keeps no token,
  so the lookups answer none for it and no token of it charges on the card API (`20111`). `cvv_status` and `id_status`
  are `1` when the field was filled and `0` when not; `card_issuer` is `1`; `error` is `null` on approval and the
  processor code's text on a decline, with `success` `false`.
- `user_form_data`: every key the charge sent other than the ones it reads, in the order received, as strings
  (simulator decision); `notify_url` is echoed there too.
- No server-side verification of a Hosted Fields result is published; `response_hash` is the only proof.

### Response Hash

`response_hash` = HMAC-SHA256, lowercase hex, over the response JSON without `response_hash`, serialised with no space
after `,` or `:`, keyed by the account secret (published rule and example, "Response Hash"; the per-user secret for
`requested_by_user` is not modelled). The simulator writes every character below a space or above `~` as `\uXXXX`
(DEL included) and `/` unescaped, as `json.dumps` in the published Python sample re-serialises, and `response_hash` is
the last key, so the answer less `,"response_hash":"…"` is the hashed text.

## Notify

`notify_url` ("URL endpoint for receiving transaction data (IPN)", published rule) is notified as the payment page's
notify is ([Browser Return and Notify](payment-page.md#browser-return-and-notify)), because no Hosted Fields notify
format is published:

- A form `POST` acknowledged by `200` `OK` and retried otherwise, sent for an approved or a declined charge and not for
  a `DCdisable` duplicate.
- Fields: `supplier`, `sum` as sent, `currency` numeric, `Response`, the `user_form_data` fields, `transaction_id`,
  `index`, `ccno`, `Responsecv`, `Responseid`, `cardtype`, `cardissuer`, `cardacquirer`, `TranzilaTK` when the charge
  was approved and `tokenize` is `true`, `txn_type`, `tranmode`, the handshake's `request_params` and
  `ConfirmationCode`. A key the charge sent under one of the notify's own names is not echoed, as on the page.
- Address: a `notify_url` must be a callback target configured for the terminal's account, else the charge is refused;
  without one, the account's one configured target stands in, and with none or several nothing is sent.
- Every field the trail withholds from a notify (`TranzilaTK`, `card_number`, `cvv`, `card_holder_id`, `myid`,
  `credit_card_number`, `card_holder_id_number`, `identity_number`) is withheld from its row.

## 3-D Secure

- A `challengeUrl` in the answer opens the simulator's challenge page ([Challenge Page](3-d-secure.md#challenge-page))
  in a frame; on success the script posts `{track_id, supplier}` to the process route and the result reaches the
  `charge` callback (vendor script).
- Every charge is authenticated, as a terminal enrolled in the service is ("only if your terminal has enrolled in the
  service", published rule): the typed number decides by the published test cards, otherwise the run's scenario on
  `3ds` and `force_challenge` (`1` challenges, anything else does not), as on the API
  ([Test Cards and Scenario Rules](3-d-secure.md#test-cards-and-scenario-rules)).
- `force_txn_on_3ds_fail` is `Y` unless sent `N` (published default), so the frictionless fail card is charged by
  default.
- A challenge answers `{"challengeUrl":"…","track_id":"…"}` with no `response_hash` (simulator decision: it is no final
  answer), records nothing and notifies nothing.
- The hidden frame tells the merchant's page, at that page's origin, to open `challengeUrl` on this script's own origin
  in a frame of the vendor script's size (400×650, in a 410×650 holder, bounded by the viewport) with a close control
  that calls nothing back, as the vendor script's does.
- The answered challenge page tells the frames of its own origin beside it the `track_id` and nothing else; the hidden
  frame takes it only from a frame of its own origin under the same page, for a challenge it is waiting on, and posts
  `track_id` and `supplier`; its answer closes the challenge frame and reaches the `charge` callback, hashed.
- That continuation completes the challenge as complete does (one transaction, once), renews the `thtk` when approved
  while it is still live (an expired `thtk` stays expired) and sends the notify; a `notify_url` that stopped being a
  callback target of the account since the charge is recorded on the trail and among the deliveries as a notify not
  sent.
- A continuation of no challenge waiting to be completed, or of one the payer has not answered, answers `errors`
  `[{code: 900, param: "track_id", message: "Transaction failed during 3D Secure validation"}]`; a `supplier` naming no
  terminal of the run answers `10013` with `param` `supplier`.

## Errors

- Client-side validation calls back `err` as `{error:"invalid_resource", error_description, messages:[{code, message,
  param}]}` (vendor script; the prose's `error.messages.forEach` agrees).
- A server refusal answers `200` `{"errors":[{code, param, message}],"transaction_response":null,"response_hash":…}`
  with codes `10000`–`10016` (published rule, "Error Messages"), `code` an integer and `message` the table's text;
  nothing is charged.
- Every key refused is answered together; the terminal and the handshake are checked once every key is admitted.
- `response_hash` is `null` when the charge names no terminal of the run, since no secret is named then.

Which condition answers which code is a simulator decision:

| Condition                                                                         | `code`, `param`                     |
|-----------------------------------------------------------------------------------|-------------------------------------|
| `terminal_name`, `thtk`, `amount`, `credit_card_number`, `expiry_month` or `expiry_year` missing or empty | `10000`, the key |
| `amount` not a positive decimal of at most 13 whole digits and 2 places            | `10006`, `amount`                   |
| `currency_code` other than `ILS`, `USD`, `EUR`                                    | `10012`, `currency_code`            |
| `tran_mode` other than `A`, `V`, `N`                                              | `10014`, `tran_mode`                |
| `payment_plan` other than `1`                                                     | `10007`, `payment_plan`             |
| `credit_card_number` not 8–19 digits passing Luhn, nor 8–10 digits passing the Isracard check (spaces dropped) | `10002`, `credit_card_number` |
| `cvv` not 3–4 digits                                                              | `10003`, `cvv`                      |
| `expiry_month` not 1–12; `expiry_year` not four digits                            | `10004`, `expiry_month`; `10005`, `expiry_year` |
| `card_holder_id_number` not 1–9 digits                                            | `10011`, `card_holder_id_number`    |
| `DCdisable` over 254 characters                                                   | `22103`, `DCdisable`, "Invalid DCdisable" |
| `terminal_name` names no terminal of the run                                       | `10013`, `terminal_name`            |
| `thtk` names no live handshake of this terminal locking `amount`                  | `912791`, `thtk`, "Illegal Operation 912791" (the published handshake refusal) |
| `notify_url` names no callback target of the terminal's account                   | `400`, `notify_url`, the reason (the payment page refuses the same address with `400`) |

`10001`, `10008`–`10010`, `10015` and `10016` are never answered: no rule above leaves them a condition.
