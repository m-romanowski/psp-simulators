# Amounts, Currencies and Identifiers

## Amounts and Field Formats

- Amounts are **decimal units, never minor units** (`number`, examples `150`, `99.9`, `0.1`, `12.50`).
- No decimal-place rule and no minimum or maximum. `> 0` on pre-authorization, capture and void, `0` meaningful on the
  sale.
- `currency` is never an enum, "Use `BRL`". Restricting to `BRL` is a simulator decision.
- A NUL character in `orderId` or `currency` on the sale, pre-authorization and Pix Checkout, in `description` on Pix
  Checkout, or in a card session's `nickname` returns `400 BAD_REQUEST` naming the field, as the Pix Banking routes do
  (simulator decision).
- `documentId`: CPF or CNPJ, digits only. Merchant on the sale, card sessions, pre-authorization, void, lookup, both Pix
  calls, and (live probe) the payment initialize. Cardholder on `tokenize-card` per the page, unobserved. The
  pre-authorization guide example sends a cardholder-shaped value.
- `paymentID` / `paymentId` per endpoint ([Payment Identifier Spelling](#payment-identifier-spelling)), a UUID.
- `pixId`: 32 lowercase hex characters in the example, the Pix `txid`.
- `rrn`, `nsu`, `authorizationCode`, `trackingNumber`, `slug`, `muid`, `payoutId`, `slugMerchant`: no published format,
  length or bound. No example value of `trackingNumber`, `nsu` or `authorizationCode` is published. `rrn` has one,
  `010008094933`, in the card webhook sample. `slug`, `muid`, `slugMerchant` are uppercase hex in every example. The
  simulator's shapes are its own: `trackingNumber` twelve digits
  (check constraint `autra_payment_tracking_number_is_twelve_digits`, `^[0-9]{12}$`), `nsu` equal to it, `rrn` twelve
  digits, `authorizationCode` six uppercase hex characters.
- The one published format is `recurringData.brandReferenceId`'s (`minLength` 1, `maxLength` 256, `^\S+$`), on a member
  this simulator does not serve ([Recurring Series](card-payments.md#recurring-series)).

## The Acquirer's Transaction Identifier

The vendor publishes one value under two names. Verbatim from the response schemas (published rule):

- `trackingNumber`: "Identificador da transação no adquirente (o \"NSU\"). Use para conciliação. Também retornado em
  `GET /v1/acquiring/payments/{paymentID}`. Ausente se o adquirente não informar."
- `nsu`: "Mesmo valor de `trackingNumber`, mantido por compatibilidade."

`trackingNumber` is the primary name, and either may be absent. The descriptions appear word for word on the sale,
pre-authorization and capture pages. The prose guide names neither field. The cross-reference names
`{paymentID}`, while the path parameter is `{paymentId}`.

Which endpoints publish which name (published rule):

| Endpoint                                        | `trackingNumber` | `nsu` | Order                                    |
|-------------------------------------------------|------------------|-------|------------------------------------------|
| `POST /v1/acquiring/payments`                   | yes              | yes   | after `installments`, before `rrn`        |
| `POST /v1/acquiring/payments/pre-authorization` | yes              | yes   | after `currency`, before `rrn`            |
| `POST .../{paymentId}/capture`                  | yes              | yes   | after `currency`, before `rrn`            |
| `POST .../{paymentId}/void`                     | yes              | **no** | **after** `rrn`, and undescribed         |
| `GET /v1/acquiring/payments/{paymentId}`        | yes              | **no** | after `rrn`, before `errors`             |
| `GET /v1/acquiring/payments`                    | yes              | **no** | after `rrn`, before `errors`             |

The pre-authorization and capture `200` mark no field required, the sale's marks four. The simulator answers every
published field it has a value for.

Simulator: a payment holds **one** transaction identifier, the single nullable `autra_payment.tracking_number`. `nsu`
is a second spelling of it.

- `autra.acquirer-transaction-identifier` `REPORTED` (default): every response above that publishes a name carries it.
  `NOT_REPORTED`: the payment is stored with no identifier, so every response about it leaves the field out (`nsu` too)
  and the inspector names none.
- The setting is read when the payment is created. Flipping it changes the next payment, never an existing one, also on
  its later capture or void.

## Payment Identifier Spelling

Per endpoint in the vendor's own schema. The simulator emits each spelling where Autra does:

| Endpoint                                             | Field        |
|------------------------------------------------------|--------------|
| `POST /v1/acquiring/payments` (both `200` variants)  | `paymentID`  |
| `POST /v1/acquiring/payments/pre-authorization`      | `paymentID`  |
| `GET /v1/acquiring/payments/{paymentId}`             | `paymentID`  |
| `POST /v1/acquiring/payments/{paymentId}/void`       | `paymentId`  |
| guide's pre-authorization example                    | `paymentId`  |
| path parameter everywhere                            | `{paymentId}`|
