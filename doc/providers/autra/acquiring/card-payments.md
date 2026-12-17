# Card Payments

Initialize, sale, pre-authorization, capture and void. Status vocabulary and normalization:
[card-payment-status.md](card-payment-status.md). `orderId` rules: [idempotency.md](idempotency.md). Field formats and
`trackingNumber` / `nsu`: [identifiers.md](identifiers.md).

## Where the Outcome Lives

**A card decline lives in the body, never in the status line.** Every page agrees:

- "Status do pagamento": "Quando o adquirente recusa, a resposta vem com `errors: [{code, msg}]` (ex.:
  `INSUFFICIENT_FUNDS`). **Não** confunda com `400` — `200` com `errors[]` é 'transação processada e recusada', `400` é
  'request mal-formado'." "Erros comuns": "**Status `200` com `errors[]` ≠ erro de API.**" "Boas práticas": "**Trate
  `200 + errors[]` como recusa**, não como erro de servidor."
- The sale's `200` schema is a `oneOf`: an object requiring `paymentID`, `status`, `amount`, `currency`, or one requiring
  `paymentID` and `errors`. The discriminator is **which field is present**. Its description: "Pagamento processado.
  Verifique o campo `status` (sucesso) ou `errors` (recusado pelo adquirente)." The saved example `Recusado` sits at
  `200`.
- The same operation's error-table preamble says `422`: "Quando a transação não é aprovada a resposta é `422` com
  `errors[]`." Its declared `422` is about something else: "`documentId` do split não é um merchant cadastrado no
  tenant".

**Which status accompanies a body-carried decline is the vendor contradicting itself**: `200` (schema) or `422` (prose).
The machine-readable `200` is the default; `autra.sale-decline-status` reaches both.

| Setting value              | Status | Body                                     | Consequence                                         |
|----------------------------|--------|------------------------------------------|-----------------------------------------------------|
| `TWO_HUNDRED_WITH_ERRORS`  | `200`  | `paymentID` and `errors[]`               | the payment's identity is on the wire               |
| `UNPROCESSABLE_WITH_ERRORS`| `422`  | `errors[]` only (`components.schemas.Error` has no other property) | the identity is lost, as on the `409` |

Either way the payment exists here, `DECLINED`, normalized to `FAILED`.

Elsewhere:

- pre-authorization and capture put a decline in `422` and publish no declined `200`. Both declare a `200` schema of
  eight properties with no `required` list at all, so the vendor marks nothing mandatory there,
- void may answer a provisional `200` ("aceito para análise"),
- OAuth has its own envelope and statuses ([OAuth](../authentication.md#oauth)).

## Payment Initialize

`POST /v1/acquiring/payments/initialize`

Published: `documentId` is the cardholder's, "CPF ou CNPJ do portador (somente números)", example `12345678901`; the
guide: at initialize "`documentId` aqui é o **portador do cartão** (o pagador)", at the payment call "o **merchant**".

**Live probe, 2026-09-22:** a live integration against `api.autra.io` sends the **merchant's** CPF/CNPJ here, as at
pre-authorization, Pix initialize and the off-session path, and the API takes it. The simulator requires the merchant's
document. This is the one place this contract knowingly contradicts the vendor.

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

- "**Curta validade** (alguns minutos) — não armazene em cache longo"; one sale per token ("FAQ").
- Only published failure: `403` "Token inválido ou IP não autorizado".
- A `transactionalToken` of this simulator neither expires nor is consumed: a session carries the moment it was opened
  and no deadline, and nothing marks one spent (`AutraSession`, `AutraSessions`). The only refusal is a token that
  names no session, so one token drives sale after sale here and one sale at Autra.
- Cross-use with the Pix initialize token: [Initialize Pix Session](pix-checkout.md#initialize-pix-session).

## Direct Sale With Tokenized Card

`POST /v1/acquiring/payments`

Required: `transactionalToken`, `documentId` (merchant), `transactionType`, `amount`, `currency`, `installments`.
Optional: `orderId`, `paymentSplit`. Exactly one of `card` or `tokenData`.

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
- `orderId`: "não / **Recomendado** — chave de idempotência".
- "**Use `card` OU `tokenData`, nunca os dois.** Se enviar os dois, o backend recusa." Prose only; the schema does not
  encode it.
- `currency`: a string, "Use `BRL`", not an enum. Simulator: `BRL` only.
- "Com `amount: 0` funciona como **validação de cartão (zero-dollar)**: verifica o cartão junto ao emissor sem cobrar."
- "**Sempre cheque o campo `status` ou `errors`** antes de declarar pago."

The `200` is a `oneOf` of two branches (published rule). The approved branch declares ten properties in this order, of
which four are required: `paymentID`, `status`, `amount`, `currency`, then optional `installments`, `trackingNumber`,
`nsu`, `rrn`, `authorizationCode`, `brandReferenceId`. The declined branch is `paymentID` and `errors`, both required.

The guide's own approved example (published example) shows four of those ten:

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440000",
  "status": "ACCEPTED",
  "amount": 150.00,
  "currency": "BRL"
}
```

The simulator answers the schema's branch, the fuller of the two and the one the reference pages are generated from,
minus `brandReferenceId` ([Recurring Series](#recurring-series)):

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

- the only endpoint here accepting `DEBIT`; nothing inside `card` is read or stored,
- `tokenData` naming neither slug: `400 BAD_REQUEST` (narrowing; the vendor publishes no required member),
- `tokenData` naming no card of the run: `422 TOKEN_NOT_AVAILABLE` (inference: the published code for an ineligible
  token). A card of the run is one tokenized on the hosted card page or a payment-method fixture's
  `providerIds.token`/`paymentMethodId`; every named half must belong to that one card,
- `transactionalToken` naming no session: `400 BAD_REQUEST` (inference, as on pre-authorization; Autra publishes no
  refusal for a sessionless token),
- `amount >= 0`; negative is `400 INVALID_AMOUNT` (inference). A zero sale writes no monetary operation,
- success `ACCEPTED` → `SUCCEEDED`, one `CAPTURE` operation,
- void of a sale is a refund: `VOIDED` / `PARTIALLY_VOIDED` → `REFUNDED` / `PARTIALLY_REFUNDED`,
- capture of a sale is refused: capture is published on pre-authorization alone, and "`PREAUTH` permanece mesmo após
  captura",
- decline `DECLINED` → `FAILED`, answer per `autra.sale-decline-status`,
- repeat of an approved `orderId`: `409 ORDER_ALREADY_APPROVED` ([Acquiring Idempotency](idempotency.md)).

### Recurring Series

**Recurring series are not served**, and `brandReferenceId` is therefore never answered anywhere, on the sale and on the
lookup alike (simulator decision; [Payment Lookup](payment-reads.md#payment-lookup)).

- Published rules: the request schema publishes eleven top-level members and `recurringData` is one of them, optional,
  "Omitido = venda comum", holding one of two fields: `isFirstRecurring` (boolean, enum `true`, "Primeira venda da
  serie") or `brandReferenceId` (string, `minLength` 1, `maxLength` 256, pattern `^\S+$`, "Identificador da serie,
  devolvido na primeira venda"), to be sent "nas vendas seguintes, normalmente com `tokenData.slugStoredCard` e sem
  CVV". The response's `brandReferenceId` is "Presente so na primeira venda de uma serie recorrente".
- This simulator keeps no series, so a sale carrying `recurringData` is **refused** `400 BAD_REQUEST`
  (`ChargeStoredCard.A_RECURRING_SERIES_IS_NOT_SERVED`) rather than accepted and answered without the identifier. The
  refusal is itself an infidelity, since real autra would charge that sale; accepting the member would answer `200`
  with no `brandReferenceId`, which leaves the second charge of the series impossible and says so nowhere. Grow's
  `paymentNum` and worldline's partial cancellation are refused the same way.
- `recurringData` is published on the sale alone; the pre-authorization request has nine members and names neither it
  nor `paymentSplit`.

## Pre-Authorization

`POST /v1/acquiring/payments/pre-authorization`

Schema required: `transactionalToken`, `documentId`, `transactionType`, `currency`, `amount`, `installments`; `orderId`,
`card`, `tokenData` optional, "Envie `card` OU `tokenData` (um dos dois é obrigatório)". `documentId`: "Documento do
merchant (CPF ou CNPJ, sem máscara)", example `25055662000190`. `transactionType`: **`CREDIT` only**.

The guide's example sends three fields, with a cardholder-shaped document:

```http
POST /v1/acquiring/payments/pre-authorization

{
  "documentId": "12345678901",
  "amount":     500.00,
  "currency":   "BRL"
}
```

`autra.pre-authorization-request-shape` chooses which is enforced.

Response: the schema publishes these eight properties in this order, none of them marked required — it carries no
`required` list for this response at all, unlike the sale's. `installments` is a request member here and is **not** in
the response. The vendor publishes no whole-response example, only per-property ones — `status` `ACCEPTED`, `amount`
`150`, `currency` `BRL` — so the values below are what the simulator answers, not what the vendor prints:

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

- `authorizationCode` is "Codigo de autorizacao do emissor"; `rrn` the card network's (see
  [The Acquirer's Transaction Identifier](identifiers.md#the-acquirers-transaction-identifier) for the two names of one
  value).
- The schema's own `status` example on this page is `ACCEPTED` (published example) and it declares no `status` enum,
  here or anywhere ([Card Payment Status](card-payment-status.md)).
- The guide's example of this response spells `paymentId` and shows `status` alone, where this page's schema spells
  `paymentID` ([Payment Identifier Spelling](identifiers.md#payment-identifier-spelling)).
- "O limite do cartão está reservado, mas o cliente **ainda não foi cobrado**".
- "**Posso capturar mais que o pré-autorizado?** Não. Apenas valor igual ou menor. Se precisar mais, faça uma nova venda
  direta pela diferença."
- "**Quanto tempo dura uma pré-autorização?** Padrão da bandeira — geralmente 5 a 7 dias. Após isso, expira
  automaticamente e o limite volta." Any expiry is a knob.
- Amount "Valor a ser reservado (> 0)"; no minimum published.
- Failures: `400` invalid body, `403` token or IP, `409` `ORDER_ALREADY_PREAUTHORIZED`, `422` declined ("o body traz
  `errors[]` com código e mensagem").
- The `409` has a description and **no `content`**; its body here is the sale's `409` envelope with this code
  (inference).
- `tokenData` naming neither slug: `400 BAD_REQUEST` (narrowing, as on the sale),
- `tokenData` naming a slug of no card of the run: `422 TOKEN_NOT_AVAILABLE`, as on the sale; nothing is reserved.

## Capture Pre-Authorization

`POST /v1/acquiring/payments/{paymentId}/capture`

The schema publishes one optional property, `amount` ("pode ser menor ou igual ao pré-autorizado"); the guide sends
`{"amount": 480.00}`. The error table also names `MISSING_DOCUMENT_ID` and `MISSING_TRANSACTIONAL_TOKEN`. Simulator
(inference): requires all three, so both codes are reachable:

```json
{
  "transactionalToken": "eyJhbGciOi...",
  "documentId": "12345678000190",
  "amount": 80.00
}
```

The `200` carries no example, but it does declare a schema (published rule): eight properties in this order, none marked
required, the same eight the pre-authorization answers. The values below are the simulator's answer, the vendor printing
none:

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

- Capture publishes no declined `200`; every decline is `422`.
- `MSG_GENERAL_ERROR` is a retryable `4xx`; the hold survives.
- No `500` is published on capture (only on the sale, `ACQUIRER_COMMUNICATION_ERROR`).
- `INVALID_STATUS` messages are unpublished; the simulator's texts are its own.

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
  cancelamento **total**." A pre-authorization that has captured nothing is released whole here, and an `amount` below
  what it reserved is refused `422 INVALID_AMOUNT` (`ReverseOrRelease.A_RESERVATION_IS_RELEASED_WHOLE`). A partial
  reversal of money already captured is served and lands at `PARTIALLY_VOIDED`.
- Response: `paymentId`, `status`, `amount`, `currency`, `rrn` ("Referência usada para correlacionar o webhook de
  settlement"), `trackingNumber` — in that order, with `rrn` before `trackingNumber`, the reverse of every other
  endpoint's order, and none marked required. This is the one acquiring response spelling the identifier `paymentId`
  with a lowercase `d`. **`nsu` is not published here**, and `trackingNumber` carries no description on this page.
- Status (closed enum): "`VOIDED` — cancelamento total aceito (síncrono, mesmo dia).", "`PARTIALLY_VOIDED` —
  cancelamento parcial aceito.", "`REFUND_PENDING` / `PARTIAL_REFUND_PENDING` — aceito para análise, o resultado
  definitivo chega depois pelo webhook `acquiring.financial_cycle`, correlacionado por `rrn`. `PENDING` nunca é retornado
  como erro."
- The trigger ("FAQ"): "Se feito no mesmo dia (antes do batch do adquirente), vira `VOIDED` e o débito **nem aparece** no
  extrato do cliente. Após o batch, vira reembolso (aparece como crédito no próximo ciclo)." Which status a resolved
  pending reversal lands on is unpublished; `REFUNDED` is the inference.
- Eligibility is the acquirer's; ineligible requests are `422` with a reason, "ex.:
  `AMOUNT_IS_HIGHER_THAN_THE_REMAINING_BALANCE`, `CANT_REFUND_TRANSACTION_FROM_TODAY`,
  `ORIGINAL_TRANSACTION_DATE_IS_TOO_OLD`, `CARD_BRAND_NOT_SUPPORTED`, `ORIGINAL_CYCLE_NOT_ACCEPTED`" (open list).
  `CANT_REFUND_TRANSACTION_FROM_TODAY` means *later*; `ORIGINAL_TRANSACTION_DATE_IS_TOO_OLD` means *never*.
- `400` `INVALID_AMOUNT` (`amount <= 0`) and `INVALID_JSON`; `403`; `404`. No `500`.

Simulator: synchronous `VOIDED` / `PARTIALLY_VOIDED` only; `REFUND_PENDING` and `PARTIAL_REFUND_PENDING` are never
written ([Pending Reversals](card-payment-status.md#pending-reversals)). A repeated full void (nothing remaining) is
`422 INVALID_STATUS` (simulator's choice; the vendor publishes no code). An uncaptured hold reports `refundsAccepted`
`true` with `refundableRemainder` zero ([State response rules](../../../core/README.md#state-response-rules)).
