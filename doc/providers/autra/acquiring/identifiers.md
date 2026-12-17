# Amounts, Currencies and Identifiers

## Amounts and Field Formats

- Amounts are **decimal units, never minor units** (`number`, examples `150`, `99.9`, `0.1`, `12.50`).
- No decimal-place rule and no minimum or maximum. `> 0` on pre-authorization, capture and void; `0` meaningful on the
  sale.
- `currency` is never an enum; "Use `BRL`". Restricting to `BRL` is a simulator decision.
- A NUL character in `orderId` or `currency` on the sale, pre-authorization and Pix Checkout, in `description` on Pix
  Checkout, or in a card session's `nickname` returns `400 BAD_REQUEST` naming the field, as the Pix Banking routes do
  (simulator decision).
- `documentId`: CPF or CNPJ, digits only. Merchant on the sale, card sessions, pre-authorization, void, lookup, both Pix
  calls, and (live probe) the payment initialize. Cardholder on `tokenize-card` per the page, unobserved. The
  pre-authorization guide example sends a cardholder-shaped value.
- `paymentID` / `paymentId` per endpoint ([Payment Identifier Spelling](#payment-identifier-spelling)); a UUID.
- `pixId`: 32 lowercase hex characters in the example; the Pix `txid`.
- `rrn`, `nsu`, `authorizationCode`, `trackingNumber`, `slug`, `muid`, `payoutId`, `slugMerchant`: no published format,
  pattern, length, bound or example value anywhere — not in the guide, not on any reference page, and not in any
  example payload, none of which shows these four fields at all; `slug`, `muid`, `slugMerchant` are uppercase hex in
  every example. The shapes this simulator emits are therefore its own decisions: `trackingNumber` and `nsu` are twelve
  digits, `rrn` twelve digits, `authorizationCode` six uppercase hex characters, `nsu` whatever `trackingNumber` is.
  The twelve digits of `trackingNumber` are enforced over the store by `autra_payment_tracking_number_is_twelve_digits`,
  whose pattern is `^[0-9]{12}$`, so a value of any other shape cannot be written at all.
- The one field of this contract that does carry a published format is the request's
  `recurringData.brandReferenceId`: `minLength` 1, `maxLength` 256, pattern `^\S+$` (published rule), on a member this
  simulator does not serve ([Recurring Series](card-payments.md#recurring-series)).

## The Acquirer's Transaction Identifier

The vendor publishes one value under two names. Verbatim from the response schemas (published rule):

- `trackingNumber`: "Identificador da transação no adquirente (o \"NSU\"). Use para conciliação. Também retornado em
  `GET /v1/acquiring/payments/{paymentID}`. Ausente se o adquirente não informar."
- `nsu`: "Mesmo valor de `trackingNumber`, mantido por compatibilidade."

So `trackingNumber` is the primary name, `nsu` repeats the same value and exists only for compatibility, and either may
be absent when the acquirer reports none. The two descriptions appear word for word on three independent reference
pages — the direct sale, the pre-authorization and the capture — which is where the whole reconciliation story lives:
the prose guide names neither field, shows neither in any example, and never uses the words `NSU`, `conciliação` or
`compatibilidade`. The `trackingNumber` description cross-references `GET /v1/acquiring/payments/{paymentID}`, whose
path parameter the vendor publishes as `{paymentId}`: the vendor's own cross-reference does not match its own path.

Which endpoints publish which name (published rule):

| Endpoint                                        | `trackingNumber` | `nsu` | Order                                    |
|-------------------------------------------------|------------------|-------|------------------------------------------|
| `POST /v1/acquiring/payments`                   | yes              | yes   | after `installments`, before `rrn`        |
| `POST /v1/acquiring/payments/pre-authorization` | yes              | yes   | after `currency`, before `rrn`            |
| `POST .../{paymentId}/capture`                  | yes              | yes   | after `currency`, before `rrn`            |
| `POST .../{paymentId}/void`                     | yes              | **no** | **after** `rrn`, and undescribed         |
| `GET /v1/acquiring/payments/{paymentId}`        | yes              | **no** | after `rrn`, before `errors`             |
| `GET /v1/acquiring/payments`                    | yes              | **no** | after `rrn`, before `errors`             |

The pre-authorization and capture `200` mark no field required, the sale's marks four; the simulator answers every
published field it has a value for.

Simulator: a payment holds **one** transaction identifier, and the two names are two spellings of it rather than two
values.

- `autra_payment` has a single nullable `tracking_number` column; there is no `nsu` column and no second generator, so
  the two names have nothing to disagree about. Twelve digits, enforced by a check constraint
  ([above](#amounts-and-field-formats)).
- `AutraAcquirerTransaction` holds the only two occurrences of either name that reach a wire or a screen, as private
  constants, and is the only class that reads `AutraPayment.trackingNumber()`; `AutraFields` carries neither name. Both
  words also appear as prose, in `AutraAcquirerReport`'s accepted-value sentences and in `AutraMerchant`'s field
  explanation, which no reader parses.
- `autra.acquirer-transaction-identifier` drives the published absence. `REPORTED`, the default, is an acquirer that
  names the transaction: every response above that publishes a name carries it. `NOT_REPORTED` is an acquirer that
  names none: the payment is stored with no identifier at all, so every response about **that payment** leaves the
  field out, `nsu` with it where `nsu` is published, and nothing in the inspector names it either.
- The setting is read once, where the payment is created, so a payment taken while the account said `REPORTED` keeps
  the identifier it was given and still carries it on a capture or a void after the account is flipped; flipping the
  setting changes what the next payment is stored with, never what an existing one holds. The absence is a property of
  the payment, not of the rendering, which is why no representation can contradict another.

## Payment Identifier Spelling

Per endpoint in the vendor's own schema; the simulator emits each spelling where Autra does:

| Endpoint                                             | Field        |
|------------------------------------------------------|--------------|
| `POST /v1/acquiring/payments` (both `200` variants)  | `paymentID`  |
| `POST /v1/acquiring/payments/pre-authorization`      | `paymentID`  |
| `GET /v1/acquiring/payments/{paymentId}`             | `paymentID`  |
| `POST /v1/acquiring/payments/{paymentId}/void`       | `paymentId`  |
| guide's pre-authorization example                    | `paymentId`  |
| path parameter everywhere                            | `{paymentId}`|
