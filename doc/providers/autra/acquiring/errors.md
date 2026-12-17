# Error Catalogue

Acquiring and OAuth. Pix Banking codes are in each Pix Banking file ([pix-banking/](../pix-banking/README.md)).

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
| `TENANT_REQUIRED`                             | `400`               | lookup, listing; unreachable here, the tenant is always resolved                    | validation         |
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
| `INTERNAL_ERROR`                              | `500`               | "Falha interna." (published example, the error table on each of the 14 subscription pages); answered here to a failure nothing on the way to the operation answered (inference) | transient |

`INSUFFICIENT_FUNDS` at `200` in the guide is the decline the payments schema routes through `AUTHORIZER_REJECTED` at
`422` with `msg` `51 - Not sufficient funds`.

`DO_NOT_HONOR`, `PROCESSOR_ERROR`, `REJECTED` and "No pre authorization found for this transaction" do not exist in
Autra's documentation. An unknown payment on capture is `404 PAYMENT_NOT_FOUND`.

## 5xx

A `5xx` is published on two namespaces, `/v1/acquiring` and `/v1/banking`, and nowhere else (published rule). Of the
189 reference pages `autra.readme.io/llms.txt` enumerates, 39 declare a `5xx` in an OpenAPI `responses` map; those 39
pages carry 40 declarations, 20 of which give the `5xx` a body, always `application/json` `$ref` to
`components.schemas.Error`, on 19 pages. The statuses are `500` (26), `502` (7) and `503` (7), and no `504` and no
`5XX` wildcard appears. 23 of the 40 are under `/v1/acquiring` (`500` 19, `502` 3, `503` 1), 18 of them with a body and
5 with none at all — the three `3ds` routes at `500`, and `capture` and `void` at `502`. The other 17 are under
`/v1/banking`.

`INTERNAL_ERROR` is the code this simulator answers with for a failure nothing planned for under `/v1/acquiring`, as
`500 application/json` `{"errors":[{"code":"INTERNAL_ERROR","msg":"Falha interna."}]}`. The evidence splits three ways:

- Published rule: 14 acquiring operations — every `subscription-plans` and `subscriptions` route — declare a `500`
  whose OpenAPI `description` is the bare string `INTERNAL_ERROR`, with a body `$ref` to `components.schemas.Error`.
- Published example: the error table in the prose of those same 14 pages carries the row
  `` | `INTERNAL_ERROR` | 500 | Falha interna. | Tente de novo; persistindo, fale com o suporte com o horário da
  chamada. | `` (28 rows across the 14 pages). "Falha interna." is therefore the vendor's own text for this code on
  this namespace, and this simulator sends it verbatim rather than a sentence of its own.
- Inference: that the code covers a failure nothing planned for on an acquiring operation that declares no `5xx` of its
  own. `INTERNAL_ERROR` appears as a `"code"` **value** on 0 of the 189 pages — only ever as a response `description`
  or in prose — and `components.schemas.Error`'s `code` is a bare `{"type": "string"}` with no enum, const, example or
  default. The reason to choose it: of the acquiring `5xx` descriptions, only three name a failure of Autra itself
  rather than of an acquirer, and the other two are tied to one operation each — `PAYMENT_LOOKUP_ERROR` (reading one
  payment) and `CHARGE_NOT_SENT` (a subscription charge Autra never dispatched). `INTERNAL_ERROR` is the only one that
  names no operation. The seven that name the acquirer are `POST /v1/acquiring/payments` and the three `3ds` routes at
  `500`, `capture` and `void` at `502`, and `fees/simulate` at `502`.

The strings "Erro interno ou na Autra" and "Erro na Autra" are **not** acquiring text: they are the `description` of
bodyless `500`s on `/v1/banking/pix/automatic/*` (two pages each), which name no code at all. No acquiring `5xx`
description contains "Autra". A gloss borrowed from another namespace is what this build's rule about asking a module
with the address forbids, so it is not used here.

The token route declares no `5xx` at all and publishes a different shape, the single `error` string, and the hosted
card page answers html, so neither is answered in the acquiring envelope and both get a bodyless `5xx`. The
`/v1/banking` fallback: [The /v1/banking Namespace](../pix-banking/README.md#the-v1banking-namespace).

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
