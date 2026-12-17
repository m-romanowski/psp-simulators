# Error Catalogue

Acquiring and OAuth. Pix Banking: [pix-banking/errors.md](../pix-banking/errors.md).

## Shapes

- acquiring (`components.schemas.Error`): `{"errors": [{"code": "BAD_REQUEST", "msg": "missing documentId"}]}`; `msg`,
  not `message`; `errors` is the only, required, top-level property. On the declined sale `200` it sits beside
  `paymentID` ([Where the Outcome Lives](card-payments.md#where-the-outcome-lives)),
- OAuth: `{"error": "invalid clientSecret"}` ([OAuth](../authentication.md#oauth)).

An address Autra does not serve, or a method one of its addresses does not answer, has no published code; the simulator
answers `text/plain` of its own, never `errors[]`.

## Codes

| Code                                          | HTTP                | Published gloss                                                                     | Class              |
|-----------------------------------------------|---------------------|-------------------------------------------------------------------------------------|--------------------|
| `BAD_REQUEST`                                 | `400`               | "Campo obrigatório faltando ou inválido. Cheque o JSON."                            | validation         |
| `INVALID_JSON`                                | `400`               | capture                                                                             | validation         |
| `MISSING_DOCUMENT_ID`                         | `400`               | capture; lookup and listing, when neither the header nor the query names a document  | validation         |
| `MISSING_TRANSACTIONAL_TOKEN`                 | `400`               | capture                                                                             | validation         |
| `INVALID_AMOUNT`                              | `400` / `422`       | `400` when `amount <= 0`, `422` when above the pre-authorized value                 | validation / state |
| `INVALID_PAYMENT_ID`                          | `400`               | lookup, a path parameter that is not a UUID                                         | validation         |
| `TENANT_REQUIRED`                             | `400`               | lookup, listing; unreachable here, the bearer resolves the tenant ([Transport](../authentication.md#transport)) | validation         |
| `INVALID_FROM`, `INVALID_TO`                  | `400`               | listing, a `from` or `to` that is no RFC3339 moment and no `YYYY-MM-DD` day         | validation         |
| `INVALID_RANGE`                               | `400`               | listing; no published condition, answered here to a `from` after its `to`           | validation         |
| `RANGE_TOO_LARGE`                             | `400`               | listing, "> 31 dias"                                                                | validation         |
| `INVALID_TYPE`                                | `400`               | listing, a `type` that is neither `SALE` nor `PREAUTH`                              | validation         |
| `INVALID_PAGE`, `INVALID_LIMIT`               | `400`               | listing, a `page` below 1 or a `limit` outside 1-200, or either that is no number    | validation         |
| `PAYMENT_LOOKUP_ERROR`                        | `500`               | lookup; unreachable here, the read touches one store and no acquirer                | transient          |
| `INSUFFICIENT_FUNDS`                          | `200` in `errors[]` | "Cartão sem saldo. Notificar cliente."                                              | decline            |
| `CARD_DECLINED`                               | `200` in `errors[]` | "Recusa genérica. Pode ser fraude, dados errados, banco bloqueando."                | decline            |
| `AUTHORIZER_REJECTED`                         | `422` in `errors[]` | "O emissor do cartão recusou. `msg` traz o código de resposta do emissor e o texto" | decline            |
| `TOKEN_NOT_AVAILABLE`                         | `422` in `errors[]` | "O token do cartão (`tokenData.slugToken`) deixou de ser elegível."                 | final, re-tokenize |
| `INVALID_CARD_BRAND`                          | `422` in `errors[]` | "Bandeira não suportada."                                                           | final              |
| `MSG_GENERAL_ERROR`                           | `422` in `errors[]` | "Erro técnico no processamento (a `msg` traz o detalhe, ex.: `502 : badGateway`)."  | transient          |
| `UNAUTHORIZED`                                | `422` in `errors[]` | "Falha técnica transitória de autenticação no processamento."                       | transient          |
| `ORDER_ALREADY_APPROVED`                      | `409`               | "`orderId` já foi aprovada antes. Não recobrar."                                    | idempotency        |
| `ORDER_ALREADY_PREAUTHORIZED`                 | `409`               | "o `orderId` já possui uma pré-autorização ativa"                                   | idempotency        |
| `INVALID_STATUS`                              | `422`               | "Pré-autorização não elegível: já capturada, já cancelada, falhou ou expirou."      | state              |
| `PAYMENT_NOT_FOUND`                           | `404`               | "`paymentId` não existe."; also another tenant's or another establishment's          | state              |
| `MERCHANT_NOT_FOUND`                          | `403` / `404` / `422` | see [Transport](../authentication.md#transport)                                   | config             |
| `SPLIT_MERCHANT_NOT_FOUND`                    | `422`               | "Algum `documentId` em `paymentSplit.splits[]` não é merchant do tenant."           | config             |
| `ACQUIRING_NOT_READY`                         | `409`               | "Merchant não está pronto para adquirência"                                         | config             |
| `INVALID_DOCUMENT`                            | `422`               | "documento não é CPF/CNPJ válido"                                                   | validation         |
| `ACQUIRER_COMMUNICATION_ERROR`                | `500`               | "Falha ao falar com o adquirente. Retry com backoff."                               | transient          |
| `AMOUNT_IS_HIGHER_THAN_THE_REMAINING_BALANCE` | `422`               | void                                                                                | state              |
| `CANT_REFUND_TRANSACTION_FROM_TODAY`          | `422`               | void                                                                                | state, retry later |
| `ORIGINAL_TRANSACTION_DATE_IS_TOO_OLD`        | `422`               | void                                                                                | final              |
| `CARD_BRAND_NOT_SUPPORTED`                    | `422`               | void                                                                                | final              |
| `ORIGINAL_CYCLE_NOT_ACCEPTED`                 | `422`               | void                                                                                | final              |
| `INTERNAL_ERROR`                              | `500`               | "Falha interna." ([5xx](#5xx))                                                      | transient          |

Published on capture, `INVALID_JSON`, `MISSING_DOCUMENT_ID` and `MISSING_TRANSACTIONAL_TOKEN` are also answered here
(simulator decision): the first two on the card session, both initializes, the sale, pre-authorization, void and Pix
Checkout; the third on the sale, pre-authorization, void and Pix Checkout.

`INSUFFICIENT_FUNDS` at `200` in the guide is the decline the payments schema routes through `AUTHORIZER_REJECTED` at
`422` with `msg` `51 - Not sufficient funds`.

`DO_NOT_HONOR`, `PROCESSOR_ERROR`, `REJECTED` and "No pre authorization found for this transaction" do not exist in
Autra's documentation. An unknown payment on capture is `404 PAYMENT_NOT_FOUND`.

## 5xx

A `5xx` is published under `/v1/acquiring` and `/v1/banking` only, per operation (published schema): 42 declarations
across the reference pages `llms.txt` enumerates, no `504`, no `5XX` wildcard. Every body is `application/json` `$ref`
`components.schemas.Error`. Two independent sweeps agree on every count here.

| Namespace       | Declarations | `500` | `502` | `503` | With body | Bodyless                                          |
|-----------------|--------------|-------|-------|-------|-----------|---------------------------------------------------|
| `/v1/acquiring` | 23           | 19    | 3     | 1     | 18        | 5: the three `3ds` routes at `500`, capture and void at `502` |
| `/v1/banking`   | 19           | 7     | 5     | 7     | 3         | 16, among them all seven `500`s                   |

Under `/v1/banking` the three with a body are `502` on `bill-payments/validate` and on `pix-payments`, and `503` on
`transactions`. No `/v1/banking` operation declares a `default` response. None of these declares a `5xx`: `GET` and
`POST` pix-keys, `PUT webhooks/{domain}`, `POST pix/charges/immediate`, `GET pix/charges/{id}`, `POST pix/reversals` and
`GET pix/reversals/{id}`.

The simulator answers a failure nothing planned for under `/v1/acquiring` with `500`
`{"errors":[{"code":"INTERNAL_ERROR","msg":"Falha interna."}]}`:

- Published rule: the 14 `subscription-plans` and `subscriptions` operations declare a `500` described `INTERNAL_ERROR`
  with an `Error` body.
- Published example: their prose error tables carry `INTERNAL_ERROR` | 500 | "Falha interna." | "Tente de novo;
  persistindo, fale com o suporte…"; the simulator sends "Falha interna." verbatim.
- Inference: that the code covers an acquiring operation declaring no `5xx`. `INTERNAL_ERROR` is a `"code"` value on no
  page, and `Error.code` has no enum. Chosen because it is the only acquiring `5xx` description that names neither an
  operation nor the acquirer.

"Erro interno ou na Autra" and "Erro na Autra" are not acquiring text: they describe bodyless `500`s on
`/v1/banking/pix/automatic/*`.

The token route (its own `error` shape, no `5xx` declared) and the hosted card page (html) get a bodyless `5xx`. The
`/v1/banking` fallback: [pix-banking/errors.md](../pix-banking/errors.md).

## Issuer Detail and Scenario Decline Codes

Issuer detail travels **inside `msg`**: `NN - text`. Published on the sale and pre-authorization: `51 - Not sufficient
funds`, `59 - Suspected fraud`, `05 - Do not honor`, `54 - Expired card`, `46 - Identification required`, `19 - Re-enter
transaction`, `61 - Exceeds withdrawal limit`. "`19` e `46` valem uma nova tentativa pelo portador" (same card, not
`retryWithAnotherSource`).

Scenario decline codes: `INSUFFICIENT_FUNDS` (vendor `msg` `insufficient funds`), `CARD_DECLINED` (**`msg` of the
simulator's own**; none published), `AUTHORIZER_REJECTED`, `TOKEN_NOT_AVAILABLE`, `INVALID_CARD_BRAND`,
`MSG_GENERAL_ERROR`, `UNAUTHORIZED`, and the five void codes. The list is shared by every acquiring operation, not per
acquiring operation, so a scenario may name a code on an operation where Autra never publishes it. It is also the list
a rule naming no operation is judged by. The Pix Banking reversal answers its own codes
([Scenarios](../pix-banking/reversals.md#scenarios)).

A scenario names a code and no text, so the `msg` beside `AUTHORIZER_REJECTED` is an account setting,
`autra.authorizer-rejected-message`, default `05 - Do not honor` and shaped `NN - text`
(`AutraAuthorizerMessage.DEFAULT`, `AutraAuthorizerMessage.SHAPE`). To decline with the issuer detail Autra publishes
inside `msg`, such as `51 - Not sufficient funds`, set that setting for the run rather than naming it on the rule.
