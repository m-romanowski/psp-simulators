# Card Payments

Status vocabulary and normalization: [card-payment-status.md](card-payment-status.md). `orderId`:
[idempotency.md](idempotency.md). Field formats, `trackingNumber` / `nsu`: [identifiers.md](identifiers.md).

## Where the Outcome Lives

**A card decline lives in the body, never in the status line.** "Erros comuns": "**Status `200` com `errors[]` ≠ erro de
API.**" ("Status do pagamento" and "Boas práticas" say the same.)

- The sale's `200` schema is a `oneOf`: an object requiring `paymentID`, `status`, `amount`, `currency`, or one requiring
  `paymentID` and `errors`. The discriminator is **which field is present**: "Verifique o campo `status` (sucesso) ou
  `errors` (recusado pelo adquirente)." The saved example `Recusado` sits at `200`.
- The same operation's error-table preamble says `422`: "Quando a transação não é aprovada a resposta é `422` com
  `errors[]`." Its declared `422` is about something else ("`documentId` do split não é um merchant cadastrado no
  tenant").

The vendor contradicts itself on the sale's decline status: `200` (schema) or `422` (prose). The machine-readable `200` is
the default; `autra.sale-decline-status` reaches both.

| Setting value              | Status | Body                                     | Consequence                                         |
|----------------------------|--------|------------------------------------------|-----------------------------------------------------|
| `TWO_HUNDRED_WITH_ERRORS`  | `200`  | `paymentID` and `errors[]`               | the payment's identity is on the wire               |
| `UNPROCESSABLE_WITH_ERRORS`| `422`  | `errors[]` only (`components.schemas.Error` has no other property) | the identity is lost, as on the `409` |

Either way the payment exists here, `DECLINED`, normalized to `FAILED`.

Elsewhere: pre-authorization and capture put every decline in `422` and publish no declined `200`; their `200` schemas
have eight properties and no `required` list. Void may answer a provisional `200` ("aceito para análise"). OAuth has its
own envelope ([OAuth](../authentication.md#oauth)).

## Payment Initialize

`POST /v1/acquiring/payments/initialize`

Published: `documentId` is the cardholder's, "CPF ou CNPJ do portador (somente números)", example `12345678901`; the
guide: at initialize "`documentId` aqui é o **portador do cartão** (o pagador)", at the payment call "o **merchant**".

**Live probe, 2026-09-22:** a live integration against `api.autra.io` sends the **merchant's** CPF/CNPJ here, as at
pre-authorization, Pix initialize and the off-session path, and the API takes it. The simulator requires the merchant's
document.

```json
{
  "documentId": "25055662000190"
}
```

Response ("Passo 1: Inicializar a sessão"); `transactionalToken` is not `required` in the schema:

```json
{
  "transactionalToken": "eyJhbGciOi..."
}
```

- "**Curta validade** (alguns minutos)"; one sale per token ("FAQ"). Only published failure: `403` "Token inválido ou IP
  não autorizado".
- Simulator: a `transactionalToken` neither expires nor is consumed. A session carries its opening moment and no
  deadline, and nothing marks one spent (`AutraSession`, `AutraSessions`); the only refusal is a token naming no
  session. One token drives sale after sale here, one sale at Autra.
- Cross-use with the Pix initialize token: [Initialize Pix Session](pix-checkout.md#initialize-pix-session).

## Direct Sale With Tokenized Card

`POST /v1/acquiring/payments`

Required: `transactionalToken`, `documentId` (merchant), `transactionType`, `amount`, `currency`, `installments`.
Optional: `orderId`, `paymentSplit`, `recurringData`. Exactly one of `card` or `tokenData`.

```json
{
  "transactionalToken": "eyJhbGciOi...",
  "documentId": "12345678000190",
  "transactionType": "CREDIT",
  "amount": 150.00,
  "currency": "BRL",
  "installments": 1,
  "orderId": "pedido-abc-123",
  "tokenData": {
    "slugToken": "slug-token-abc",
    "slugStoredCard": "slug-stored-card-xyz"
  }
}
```

- `transactionType`: `CREDIT` or `DEBIT`. `installments`: "`1` = à vista. `2-12` = parcelado."
- `orderId`: "**Recomendado** — chave de idempotência".
- "**Use `card` OU `tokenData`, nunca os dois.**" Prose only; the schema does not encode it.
- `currency`: a string, "Use `BRL`", not an enum. Simulator: `BRL` only.
- "Com `amount: 0` funciona como **validação de cartão (zero-dollar)**".

The `200` is a `oneOf` (published rule). The approved branch declares ten properties in this order, four required:
`paymentID`, `status`, `amount`, `currency`, then optional `installments`, `trackingNumber`, `nsu`, `rrn`,
`authorizationCode`, `brandReferenceId`. The declined branch is `paymentID` and `errors`, both required. The guide's
approved example (published example) shows four of the ten:

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440000",
  "status": "ACCEPTED",
  "amount": 150.00,
  "currency": "BRL"
}
```

The simulator answers the schema's branch, the fuller one and the source of the reference pages, minus
`brandReferenceId` ([Recurring Series](#recurring-series)):

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440000",
  "status": "ACCEPTED",
  "amount": 150.00,
  "currency": "BRL",
  "installments": 1,
  "trackingNumber": "400111222333",
  "nsu": "400111222333",
  "rrn": "112676199769",
  "authorizationCode": "A1B2C3"
}
```

The declined branch (example `Recusado`, also `200`):

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440001",
  "errors": [
    {
      "code": "INSUFFICIENT_FUNDS",
      "msg": "insufficient funds"
    }
  ]
}
```

Simulator:

| Case                                         | Answer                                                                                                        | Evidence                              |
|----------------------------------------------|---------------------------------------------------------------------------------------------------------------|---------------------------------------|
| `transactionType` `DEBIT`                    | accepted; the only endpoint here that does                                                                    |                                       |
| `card`                                       | nothing inside it is read or stored                                                                           |                                       |
| `card` and `tokenData` both, or neither      | `400 BAD_REQUEST`                                                                                             |                                       |
| `tokenData` naming neither slug              | `400 BAD_REQUEST`                                                                                             | narrowing; no required member published |
| `tokenData` naming no card of the run        | `422 TOKEN_NOT_AVAILABLE`; a card of the run is one tokenized on the hosted card page or a fixture's `providerIds.token`/`paymentMethodId`, and every named half must belong to that one card | inference: the published code for an ineligible token |
| `transactionalToken` naming no session       | `400 BAD_REQUEST`; Autra publishes no refusal for it                                                          | inference                             |
| `amount` below zero                          | `400 INVALID_AMOUNT`; zero is accepted and writes no monetary operation                                       | inference                             |
| `paymentSplit`                               | accepted and not read; `SPLIT_MERCHANT_NOT_FOUND` is never answered                                           | code: `ChargeStoredCard` reads no such member |
| `recurringData`                              | `400 BAD_REQUEST` ([Recurring Series](#recurring-series))                                                     | simulator decision                    |
| repeat of an approved `orderId`              | `409 ORDER_ALREADY_APPROVED` ([Acquiring Idempotency](idempotency.md))                                        | published rule                        |
| approved                                     | `ACCEPTED` → `SUCCEEDED`, one `CAPTURE` operation                                                             |                                       |
| declined                                     | `DECLINED` → `FAILED`, status per `autra.sale-decline-status`                                                 |                                       |
| a later void                                 | a refund: `VOIDED` / `PARTIALLY_VOIDED` → `REFUNDED` / `PARTIALLY_REFUNDED`                                   |                                       |
| a later capture                              | refused: capture is published on pre-authorization alone, and "`PREAUTH` permanece mesmo após captura"         |                                       |

### Recurring Series

Published rules: `recurringData` is an optional sale member, "Omitido = venda comum", holding `isFirstRecurring` (boolean,
enum `true`, "Primeira venda da serie") or `brandReferenceId` (string, `minLength` 1, `maxLength` 256, pattern `^\S+$`,
"Identificador da serie, devolvido na primeira venda"), sent "nas vendas seguintes, normalmente com
`tokenData.slugStoredCard` e sem CVV". The response's `brandReferenceId` is "Presente so na primeira venda de uma serie
recorrente". The request schema has eleven top-level members; the pre-authorization's has nine and names neither
`recurringData` nor `paymentSplit`.

This simulator keeps no series, so a sale carrying `recurringData` is refused `400 BAD_REQUEST`
(`ChargeStoredCard.A_RECURRING_SERIES_IS_NOT_SERVED`), and `brandReferenceId` is never answered, on the sale or the
lookup (simulator decision). Real Autra would charge that sale; accepting it without the identifier would make the
second charge of the series impossible and say so nowhere.

## Pre-Authorization

`POST /v1/acquiring/payments/pre-authorization`

Schema required: `transactionalToken`, `documentId`, `transactionType`, `currency`, `amount`, `installments`; optional
`orderId`, `card`, `tokenData`, "Envie `card` OU `tokenData` (um dos dois é obrigatório)". `documentId`: "Documento do
merchant (CPF ou CNPJ, sem máscara)", example `25055662000190`. `transactionType`: **`CREDIT` only**. Amount "Valor a ser
reservado (> 0)", no minimum.

The guide's example sends three fields, with a cardholder-shaped document; `autra.pre-authorization-request-shape`
chooses which is enforced:

```http
POST /v1/acquiring/payments/pre-authorization

{
  "documentId": "12345678901",
  "amount":     500.00,
  "currency":   "BRL"
}
```

Response: eight properties in this order, none required. `installments` is not among them. The vendor publishes only
per-property examples (`status` `ACCEPTED`, `amount` `150`, `currency` `BRL`), so the values below are the simulator's:

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440000",
  "status": "ACCEPTED",
  "amount": 500.00,
  "currency": "BRL",
  "trackingNumber": "400111222333",
  "nsu": "400111222333",
  "rrn": "112676199769",
  "authorizationCode": "A1B2C3"
}
```

- `authorizationCode` is "Codigo de autorizacao do emissor"; `rrn` the card network's
  ([The Acquirer's Transaction Identifier](identifiers.md#the-acquirers-transaction-identifier)).
- `status` has no enum ([Card Payment Status](card-payment-status.md)). The guide's example spells `paymentId`
  ([Payment Identifier Spelling](identifiers.md#payment-identifier-spelling)).
- "O limite do cartão está reservado, mas o cliente **ainda não foi cobrado**". Capture takes at most the reserved
  amount; a hold lapses after the brand's period, "geralmente 5 a 7 dias" (FAQ). The simulator never expires a hold.
- Failures: `400` invalid body, `403` token or IP, `409` `ORDER_ALREADY_PREAUTHORIZED`, `422` declined with `errors[]`.
  The `409` has a description and **no `content`**; here its body is the sale's `409` envelope with this code
  (inference).

Simulator, as on the sale: `tokenData` naming neither slug `400 BAD_REQUEST` (narrowing); a slug of no card of the run
`422 TOKEN_NOT_AVAILABLE`, nothing reserved; `transactionalToken` naming no session `400 BAD_REQUEST` (inference; no
published refusal).

## Capture Pre-Authorization

`POST /v1/acquiring/payments/{paymentId}/capture`

The schema publishes one optional property, `amount` ("pode ser menor ou igual ao pré-autorizado"); the guide sends
`{"amount": 480.00}`. The error table also names `MISSING_DOCUMENT_ID` and `MISSING_TRANSACTIONAL_TOKEN`, so the
simulator requires all three (inference):

```json
{
  "transactionalToken": "eyJhbGciOi...",
  "documentId": "12345678000190",
  "amount": 80.00
}
```

The `200` has no example but a schema (published rule): the pre-authorization's eight properties, none required. The
values are the simulator's:

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440000",
  "status": "CAPTURED",
  "amount": 80.00,
  "currency": "BRL",
  "trackingNumber": "400111222333",
  "nsu": "400111222333",
  "rrn": "112676199769",
  "authorizationCode": "A1B2C3"
}
```

| HTTP  | `code`                                                                                 | Published meaning                                                                                        |
|-------|----------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------|
| `400` | `INVALID_JSON`, `MISSING_DOCUMENT_ID`, `MISSING_TRANSACTIONAL_TOKEN`, `INVALID_AMOUNT` | "Body inválido (`amount` deve ser > 0, não envie `card`/`tokenData` na captura)."                        |
| `404` | `PAYMENT_NOT_FOUND`                                                                    | "`paymentId` não existe no seu tenant."                                                                  |
| `422` | `INVALID_STATUS`                                                                       | "Pré-autorização não elegível: já capturada, já cancelada, falhou ou expirou. A mensagem diz qual caso." |
| `422` | `INVALID_AMOUNT`                                                                       | "`amount` maior que o valor pré-autorizado."                                                             |
| `422` | `AUTHORIZER_REJECTED` in `errors[]`                                                    | "O emissor recusou a captura, `msg` traz o código de resposta."                                          |
| `422` | `MSG_GENERAL_ERROR` in `errors[]`                                                      | "Erro técnico transitório no processamento — retente, a reserva continua de pé."                         |

- `MSG_GENERAL_ERROR` is a retryable `4xx`; the hold survives.
- No `500` is published on capture (only on the sale, `ACQUIRER_COMMUNICATION_ERROR`).
- Simulator: `card` or `tokenData` on a capture is `400 INVALID_JSON`. `INVALID_STATUS` messages are unpublished; the
  simulator's texts are its own.

## Void and Cancellation

`POST /v1/acquiring/payments/{paymentId}/void`

Schema: `transactionalToken`, `documentId`, `amount` required, `currency` optional. The guide calls it twice with no
body. `autra.void-request-shape` chooses.

```json
{
  "transactionalToken": "eyJhbGciOi...",
  "documentId": "12345678000190",
  "amount": 100.00,
  "currency": "BRL"
}
```

- "Envie `amount` com o valor a cancelar (`amount > 0`): menor que o valor original = cancelamento **parcial**, igual =
  cancelamento **total**."
- Response: `paymentId`, `status`, `amount`, `currency`, `rrn` ("Referência usada para correlacionar o webhook de
  settlement"), `trackingNumber`, none required ([identifiers.md](identifiers.md) for the spelling, the order and the
  missing `nsu`).
- Status (closed enum): `VOIDED` "cancelamento total aceito (síncrono, mesmo dia)", `PARTIALLY_VOIDED` "cancelamento
  parcial aceito", `REFUND_PENDING` / `PARTIAL_REFUND_PENDING` "aceito para análise", resolved later by
  `acquiring.financial_cycle` by `rrn`; "`PENDING` nunca é retornado como erro". Autra pends a void made after the
  acquirer's batch (FAQ); which status a resolved one lands on is unpublished, `REFUNDED` is the inference.
- Eligibility is the acquirer's: `422` with a reason, "ex.: `AMOUNT_IS_HIGHER_THAN_THE_REMAINING_BALANCE`,
  `CANT_REFUND_TRANSACTION_FROM_TODAY`, `ORIGINAL_TRANSACTION_DATE_IS_TOO_OLD`, `CARD_BRAND_NOT_SUPPORTED`,
  `ORIGINAL_CYCLE_NOT_ACCEPTED`" (open list). `CANT_REFUND_TRANSACTION_FROM_TODAY` means *later*;
  `ORIGINAL_TRANSACTION_DATE_IS_TOO_OLD` means *never*.
- `400` `INVALID_AMOUNT` (`amount <= 0`) and `INVALID_JSON`; `403`; `404`. No `500`.

Simulator:

- Synchronous `VOIDED` / `PARTIALLY_VOIDED` only; the pending statuses are never written
  ([Pending Reversals](card-payment-status.md#pending-reversals)).
- No `amount` (the guide's bodyless call): the whole remainder.
- The presets `cancel-hold-success`, `refund-full-success` and `refund-partial-then-full` all expand to one successful
  `VOID`. `refund-partial-then-full` has no partial first leg, and it is not refused (`AutraPresets`).
- An `amount` above the remainder: `422 AMOUNT_IS_HIGHER_THAN_THE_REMAINING_BALANCE`. Nothing remaining (a repeated
  full void): `422 INVALID_STATUS` (simulator decision; no published code).
- A pre-authorization that has captured nothing is released whole; an `amount` below what it reserved is
  `422 INVALID_AMOUNT` (`ReverseOrRelease.A_RESERVATION_IS_RELEASED_WHOLE`). A partial reversal of captured money is
  served and lands `PARTIALLY_VOIDED`.
- An uncaptured hold reports `refundsAccepted` `true` with `refundableRemainder` zero
  ([State response rules](../../../core/payment-objects.md#state-response-rules)).
