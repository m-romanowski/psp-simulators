# Tranzila Card API

`POST /v1/transaction/credit_card/create`: every `txn_type`, the amount, the reference rules between an original and
its follow-ons, and the codes the route answers. Authentication, hosts and settings:
[README](README.md#authentication-and-transport). 3-D Secure on this route: [3-d-secure.md](3-d-secure.md).
`DCdisable`: [duplicates-and-handshake.md](duplicates-and-handshake.md#duplicates-and-dcdisable).

## Create a Credit Card Transaction

Required: `terminal_name`, `expire_month`, `expire_year`, `card_number` (published schema).

| Field                       | Published                                                                                     | Simulator                                                                   |
|-----------------------------|-----------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------|
| `terminal_name`             | string                                                                                        | must name the account the app key names, else `401` `20002`                 |
| `txn_type`                  | `debit`, `credit`, `verify`, `force`, `cancel`, `reversal`, `sto`; default `debit`            | `sto` refused `20004`                                                       |
| `verify_mode`               | integer `2`, `5`, `6`                                                                         | `6` refused `20004`; required with `verify`                                 |
| `card_number`               | string, 8–19; a token goes here: "A Tranzila token replaces **only the full card number**"    | digits only: a card number, and a new token is minted; with a letter: a token, which must be one this run minted (a payment page's `TranzilaTK` included) or a seeded fixture's, else `20111`; an Apple Pay token is refused `20111` on a `debit` or `verify` ([Apple Pay and Google Pay](payment-page.md#apple-pay-and-google-pay)) |
| `expire_month`, `expire_year` | integer 1–12; integer, example `2025`                                                       | required, as the schema says, also with a token; not on `cancel`            |
| `cvv`                       | string 3–4, "can be null"                                                                     | optional; answered in `Responsecvv`                                         |
| `card_holder_id`            | string, length 9                                                                              | optional; answered in `Responseid`                                          |
| `txn_currency_code`         | ISO 4217 alpha-3, default `ILS`                                                               | the Transactions API enum; on a follow-on, absent or equal to the original's, else `400` `20004` |
| `items[]`                   | required per item `name`, `units_number` (integer), `unit_price` (number)                     | the amount ([Amount](#amount))                                              |
| `reference_txn_id`          | integer                                                                                       | names the original for `force`, `reversal`, `credit`, `cancel`              |
| `authorization_number`      | string; "REQUIRED when txn_type is `credit`, `reversal` or `cancel` … Ignored for other transaction types" | [Per Transaction Type](#per-transaction-type)                    |
| `payment_plan`              | `1`, `6`, `8`; default `1`                                                                    | anything but `1` refused `20004` (instalments out of scope)                 |
| `pan_entry_mode`            | `50`, `51`, `52`                                                                              | accepted, echoed                                                            |
| `user_defined_fields[]`     | `{name, value}`                                                                               | `DCdisable` read; stored and answered by the lookups but for a name the trail withholds as an identity and a name arriving after the terminal's 25th ([User-Defined Fields](lookups.md#user-defined-fields)) |
| `client`, `remarks`, `response_language`, `created_by_user`, `created_by_system` | published schema                        | accepted, echoed in `original_request`                                      |
| `activate_3ds`, `3ds_settings` | 3DS schema, same route                                                                     | [3-d-secure.md](3-d-secure.md)                                              |

Simulator decisions on the schema:

- An out-of-scope value the schema admits (`sto`, `verify_mode` `6`, `payment_plan` `6`/`8`) is refused `20004`, so a
  client learns it was not performed instead of reading a success.
- A body field outside both the Transactions API schema and the 3DS schema, other than the top-level
  `auth_3ds_redirect` and `force_txn_on_3ds_fail` ([3-d-secure.md](3-d-secure.md#create-with-3-d-secure)), is a schema
  mismatch, refused `20004`, so `verfiy_mode` (the hidden page's spelling) is refused rather than silently read.
- Every schema violation answers `20004`; `20003` is never answered.

Success (published schema, `200`; field names published, values illustrative):

```json
{
  "error_code": 0,
  "message": "success",
  "transaction_result": {
    "processor_response_code": "000",
    "transaction_id": 12345,
    "auth_number": "0587923",
    "Responsecvv": "1",
    "Responseid": "0",
    "club_number": "088",
    "card_type": 2,
    "card_type_name": "Visa",
    "currency_code": "ILS",
    "expiry_month": 7,
    "expiry_year": 25,
    "payment_plan": 1,
    "token": "t5d55d2922ca4024245",
    "last_4": "4245",
    "card_mask": "458021xxxxxx4245",
    "card_locality": "domestic",
    "amount": 10.53,
    "txn_type": "debit",
    "tranmode": "A"
  },
  "original_request": {}
}
```

- `transaction_id` integer, never `0`, `expiry_year` YY, `currency_code` ISO alpha-3, `amount` "transaction amount in
  currency" (published schema).
- `Responsecvv` / `Responseid`: `0` not entered, `1` entered and valid, `2` invalid, `3` not checked (published schema).
  Simulator decision: `1` when sent, `0` when not, unless a scenario says otherwise.
- `token`: "applies only to tokens service subscribers" (published schema). Simulator decision: always answered, as for
  a subscribed terminal, because a run's later `force`, `credit` and repeat charges need it. Format: `t`, 14 hex
  digits and the card's last four, 19 characters (simulator decision). The Hosted Fields examples' tokens end in the
  card's last four (`me4b50240d8c6222312` / `2312`, `s9aa520a6e14fac5178` / `5178`, `Ua19f41b365c87a9943` / `9943`,
  `Mc7fcd54jdk41a62716` / `2716`, published example); the API's and the 3DS examples' tokens (`O5d55d2922ca4021382`,
  `Q823424234234dfsgdf029`) do not.
- `card_type`: the API's values ("shva card type") are unpublished; the simulator answers the page's `cardtype` table
  (`1` Mastercard … `6` Maestro) from the card prefix. `card_locality`: always `domestic` (simulator decision).
- `tranmode`: none on a `reversal`, because the lookups' `tranmode` table publishes none for it.
- `original_request` is "The original JSON sent in the request"; the simulator masks `card_number` and answers `cvv` as
  `***`, as the 3DS complete example does.

## Amount

There is no top-level amount; the request schema has no amount field (published schema). The amount is Σ
`unit_price` × `units_number` over `items`, in decimal currency units (`unit_price` `10.53`, published example).

| Item field                 | Published                                                                                       | Simulator                                                     |
|----------------------------|-------------------------------------------------------------------------------------------------|---------------------------------------------------------------|
| `price_type`               | `N` "Net (excluding VAT)", `G` "Gross (including VAT)" (Transactions API schema); "if Net, VAT is added to sent amount", default `G`, is published for the STO item's `priceType` (3DS and hidden page schema) | `G`: the item as sent, lexical form kept; `N`: VAT added, the item rounded half-up to 2 decimals (inference: the STO item's arithmetic applied to card items) |
| `vat_percent`              | number, no description (Transactions API schema); "if omitted, current Bank Of Israel VAT will be used" for the STO item (3DS schema) | the rate for an `N` item; omitted: 18, the value of the Transactions API's own example (`price_type: G`, `vat_percent: 18`) (inference) |
| `discount`, `discount_type`, `to_txn_currency_exchange_rate`, `type` `C` | published schema, arithmetic unpublished                          | refused `20004`                                               |
| `currency_code` other than the transaction's currency (the original's on a follow-on) | published schema, conversion unpublished | refused `20004`                                    |
| any other field            | outside the schema                                                                              | refused `20004`                                               |

## Per Transaction Type

| `txn_type`           | Published                                                                                                   | Simulator                                                                                                                       |
|----------------------|-------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------|
| `debit`              | "Charges the card" (published rule)                                                                         | approved `000`, or the scenario's decline                                                                                       |
| `verify` + `2`       | "J2 verification. Checks the card without capturing funds."                                                 | approved at `tranzila.verification-approval-code`; nothing held                                                                 |
| `verify` + `5`       | "J5 authorization. Reserves credit for the specified amount. The actual charge is later performed using `txn_type=force`." | approved at `tranzila.verification-approval-code`; a hold lives `tranzila.j5-validity` on the run clock               |
| `force`              | J5 capture; example sends `reference_txn_id`, card, items, no `authorization_number`                        | `reference_txn_id` must name a live J5 of the same terminal; one `force` per J5; amount ≤ J5 amount else processor code `507`   |
| `reversal`           | "Releases a reserved credit amount from a J5 authorization transaction (`verify_mode=5`)"                   | releases a live, unforced J5 in full; a partial reversal is unpublished and not served                                          |
| `credit`             | "Credits funds back to the cardholder"; `23002` "Already Credited this transaction id", "id 4 - sum is larger than the original debit transaction" | one approved `credit` per `debit` or `force`, at most its amount; partial allowed; a declined `credit` does not use it; not after a `cancel` |
| `cancel`             | "Cancels a `debit` or `credit` transaction"; example carries no card, expiry or items                       | cancels a `debit`, `force` or `credit` in full, at any time (a cancel after settlement is unpublished); not after a `credit`; card fields not required |

A follow-on (`force`, `reversal`, `credit`, `cancel`) takes the original's currency; a different `txn_currency_code` on
it is refused `400` `20004`, before the `DCdisable` length check (`22103`), the `DCdisable` duplicate answer and any rule
below that answers `200`, because a schema-class refusal precedes the application errors.

Reference rules (`20112`, `21100`, `21101`, `22100`, `22101`, `23001`, `23002` are published codes; which condition
answers which is a simulator decision unless the code's own text says it):

| Condition                                                                  | Answer                                                     |
|----------------------------------------------------------------------------|------------------------------------------------------------|
| `reference_txn_id` names no transaction of this terminal                   | `20112` "Original transaction not found"                   |
| `reference_txn_id` missing on `force`, `reversal`, `credit`, `cancel`       | `21101` "Provided index was empty"                         |
| `authorization_number` empty on `credit`, `reversal`, `cancel`              | `22101` "Empty authorization number"                       |
| `authorization_number` differs from the original's `auth_number`            | `22100` "Authorization number is not equal to the transaction value" |
| `authorization_number` on `force`                                           | optional; checked as above when present                    |
| `credit` of a cancelled transaction                                         | `23001` "id 1 - Attempting to credit a transaction that has already been canceled" |
| a second `credit` of the same original                                      | `23002` "Already Credited this transaction id"             |
| `credit` above the original                                                 | `23002` "id 4 - sum is larger than the original debit transaction" |
| `credit` with a different card than the original                            | `20112` ("uncreditable origin" text)                       |
| `force` or `reversal` of a J5 already forced, reversed or past validity     | `20112` ("uncreditable origin" text)                       |
| `cancel` of a transaction already credited                                  | `20112` ("uncreditable origin" text)                       |
| `cancel` of a transaction already cancelled                                 | `20112` ("uncreditable origin" text)                       |
| `debit` or `verify` with an Apple Pay token                                 | `20111` "Provided token check failure"                     |
| `force` or `credit` with an Apple Pay token of another payment              | `20112` ("uncreditable origin" text)                       |

- Partial `force` (lower than the J5 amount) is allowed and closes the J5: "partial force is supported" (vendor
  correspondence); nothing published contradicts it, and multiple captures per J5 are unpublished.
- `force`, `reversal` and a token `debit` need no CVV (vendor correspondence; the schema makes `cvv` optional anyway).
- A J5 past `tranzila.j5-validity` answers `20112` because the hold no longer exists to act on; validity is
  "acquirer-defined" (vendor correspondence) and unpublished.
- A `credit` and a `cancel` of one original exclude each other: whichever is approved first settles it.
- Simulator decision: the same card is the same last four, expiry month and year and card type, and the same first
  six digits when both masks show them (a seeded token's mask shows none); no value derived from the full card
  number is stored.

## Response Codes

`processor_response_code` carries a code of the published table (`PB/transaction-response-codes`); "Those are
application error codes, response code will be **success (200)**". The simulator answers this subset:

| Code  | Published text (code table)                                                                          | When                                          |
|-------|------------------------------------------------------------------------------------------------------|-----------------------------------------------|
| `000` | "Transaction approved."                                                                              | approved `debit`, `force`, `credit`, `cancel`, `reversal` |
| `777` | "operation completed (success code for operations in which no transaction is recorded, including J2 and J5)" (Hebrew text, translated) | approved J2, J5 or page `K` at the default setting |
| `507` | "actual transaction amount higher than the approved amount" (Hebrew text, translated)               | `force` above the J5 amount                   |
| `001` | "Blocked confiscate card. Please check and enter the credit number again."                           | a scenario's decline                          |
| `002` | "Stolen confiscate card. Please check and enter the credit number again."                            | a scenario's decline                          |
| `003` | "Contact credit company to approve the transaction."                                                 | a scenario's decline                          |
| `004` | "Refusal. Please contact the card owner to check the reason with his credit company."                | a scenario's decline                          |
| `005` | "Forged confiscate card."                                                                            | a scenario's decline                          |
| `006` | "Incorrect identity number or CVV."                                                                  | a scenario's decline                          |
| `012` | "Unauthorized card for this terminal."                                                               | a scenario's decline                          |
| `015` | "Expired card. Please check the expiration date again."                                              | a scenario's decline                          |
| `016` | "Unauthorized currency."                                                                             | a scenario's decline                          |
| `017` | "Unauthorized credit type for this transaction."                                                     | a scenario's decline                          |
| `900`–`928`, `930` | "Transaction failed at 3D Secure authentication stage." … (3DS Errors tab); `900` answered with the API's own "Transaction failed during 3D Secure validation" | a failed 3-D Secure authentication ([3-d-secure.md](3-d-secure.md)), or a scenario's failure of operation `3ds` only |

`shva` ("Pending SHVA response.") and `010` ("Partial confirmation") are never answered: no published read resolves a
pending answer, and no published field carries a partially confirmed amount.

An approved J2 or J5 (`777`, or `000` by setting) answers `error_code` `0`.

Simulator decision, decline envelope: `200`, `error_code` the processor code as an integer (`4` for `004`, `507`),
`message` the code's text above, and `transaction_result` with `processor_response_code` and `transaction_id`. No
decline body is published; `error_code` is "0 - success, others - failure" (published schema), and the code table is
the only failure vocabulary.

## Application Error Codes

Answered at HTTP `200` with `{"error_code": <integer>, "message": "<text>"}` (published schema, "The response can be 200
with an Application error code"):

| Code    | Published text                                                                     |
|---------|------------------------------------------------------------------------------------|
| `20111` | Provided token check failure                                                       |
| `20112` | "Original transaction not found"; "An origin transaction index is linked to an uncreditable origin transaction (e.g., rejected or non-existent index) or an attempt to credit a different card than the one originally charged." |
| `21100` | Transaction index is not equal to original transaction index                       |
| `21101` | Provided index was empty                                                           |
| `22100` | Authorization number is not equal to the transaction value                         |
| `22101` | Empty authorization number                                                         |
| `22103` | Invalid DCdisable                                                                  |
| `23001` | "Original transaction authorization number is invalid."; "id 1 - Attempting to credit a transaction that has already been canceled" |
| `23002` | "Already Credited this transaction id"; "id 4 - sum is larger than the original debit transaction" |
| `900`   | Transaction failed during 3D Secure validation (3DS spec)                          |

`21100` is never answered: no request field carries a second index to compare.
