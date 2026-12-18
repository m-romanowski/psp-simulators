# Payment Lookup and Listing

Neither read calls the acquirer here. Card has a lookup, Pix does not. On both reads a published parameter value is
accepted and an unpublished one refused, so no refusal tells the simulator from Autra (simulator decision).

Common to both:

- Merchant document required: header `X-Merchant-Document` ("**Preferido**: mantém o documento fora da URL e dos logs
  de acesso") or query `documentId`. "Um dos dois (header ou `documentId`) é obrigatório." A call sending both is read
  by the header (simulator decision).
- `MERCHANT_NOT_FOUND` is `404`, never `autra.merchant-not-found-status`: these two routes publish one status for it.
- `INVALID_DOCUMENT` (`422`) answers a document that is not digits only or is over 32 characters, the shape account
  configuration enforces. The vendor also checks CPF and CNPJ check digits. This simulator does not, because a run's
  accounts may hold any digits-only document (simulator decision).
- This simulator's own OpenAPI view under `src/main/resources/static/openapi` lists none of the query parameters or the
  header (a provider route binds none). They are specified here.

## Payment Lookup

`GET /v1/acquiring/payments/{paymentId}`. "Somente leitura — nunca chama o adquirente." It takes no scenario decision,
records no keyed exchange and changes nothing, so it is the one acquiring route here that never needs the establishment
to be ready to transact ("Diferente de capture e void, esta rota não exige que o estabelecimento esteja pronto para
transacionar").

"O pagamento só é devolvido se pertencer ao mesmo tenant **e** ao mesmo estabelecimento informado, caso contrário a
resposta é `404 PAYMENT_NOT_FOUND`."

The vendor publishes the shape and **no example**. The block below is this contract's illustration with made-up values,
in the schema's order without `errors` (after `trackingNumber`) and `brandReferenceId` (last). `maskedCard` is shown as
the vendor declares it, and the simulator never sends it. `nsu` is not a property here. `trackingNumber` is, undescribed on
this page ([The Acquirer's Transaction Identifier](identifiers.md#the-acquirers-transaction-identifier)).

```json
{
  "paymentID": "550e8400-e29b-41d4-a716-446655440000",
  "orderId": "pedido-abc-123",
  "type": "PREAUTH",
  "status": "CAPTURED",
  "voidRetryable": false,
  "amount": 500.00,
  "refundedAmount": 0.00,
  "currency": "BRL",
  "documentId": "12345678000190",
  "transactionType": "CREDIT",
  "transactionMethod": "TOKEN",
  "installments": 1,
  "maskedCard": "411111******1111",
  "authorizationCode": "A1B2C3",
  "rrn": "010008094933",
  "trackingNumber": "400111222333",
  "createdAt": "2026-07-27T22:18:42Z",
  "updatedAt": "2026-07-27T22:20:10Z",
  "events": [
    { "type": "PREAUTH", "status": "ACCEPTED", "amount": 500.00, "at": "2026-07-27T22:18:42Z" },
    { "type": "CAPTURE", "status": "CAPTURED", "amount": 500.00, "at": "2026-07-27T22:20:10Z" }
  ]
}
```

Failures (published rule):

- `400` `INVALID_PAYMENT_ID`, `TENANT_REQUIRED`, `MISSING_DOCUMENT_ID`.
- `403` (no code).
- `404` `PAYMENT_NOT_FOUND` "(inexistente, de outro tenant ou de outro estabelecimento)" or `MERCHANT_NOT_FOUND`.
- `422` `INVALID_DOCUMENT` "documento não é CPF/CNPJ válido".
- `500` `PAYMENT_LOOKUP_ERROR`.

Only the `500` declares a body schema. The other codes live in the description prose. The `200` schema has **no `required` array**. There is no
`capturedAmount` or `voidedAmount`.

Each property, in the vendor's order, with its published rule and what the simulator answers. A property the simulator
has no value for is left out, never sent empty. The `200` marks nothing required.

| # | Property            | Published rule                                                                 | Simulator answers                                                                 |
|---|---------------------|--------------------------------------------------------------------------------|-----------------------------------------------------------------------------------|
| 1 | `paymentID`         |                                                                                | stored `payment_id`, capital `D`, the path parameter is `paymentId`               |
| 2 | `orderId`           |                                                                                | stored `order_id`, absent when the payment's call sent none                       |
| 3 | `type`              | `SALE` or `PREAUTH`, "`PREAUTH` permanece mesmo após captura"                  | stored `payment_type`, set when the payment is made                               |
| 4 | `status`            | open                                                                            | stored `native_status`                                                            |
| 5 | `voidRetryable`     | true "quando ainda faz sentido chamar o void (reserva/venda ativa)", false "quando já foi cancelado, capturado, liquidado ou nunca reservou valor" | `AutraPayment.isAReservationOrSaleNothingHasClosed()` and value left to return: `CAPTURED`, `VOIDED`, `PARTIALLY_VOIDED`, `DECLINED`, a released hold and a zero-amount sale read `false` |
| 6 | `amount`            |                                                                                | stored `amount`                                                                   |
| 7 | `refundedAmount`    | "Soma já devolvida via void/refund"                                            | the operation log's refunded total, `0` when none                                 |
| 8 | `currency`          |                                                                                | stored `currency`                                                                 |
| 9 | `documentId`        |                                                                                | stored `document_id`                                                              |
| 10| `transactionType`   | "`CREDIT`, `DEBIT` ou `PRE_AUTHORIZATION` (marcador de pré-autorização)"       | stored `transaction_type`                                                         |
| 11| `transactionMethod` | `CARD` or `TOKEN`                                                              | `TOKEN` when the payment names a slug, else `CARD` (inference)                    |
| 12| `installments`      |                                                                                | stored `installments`                                                             |
| 13| `maskedCard`        | a bare `{"type": "string"}` everywhere: no description, example, format or pattern | **never**: no card number is kept on a payment (the sale's `card` is redacted from the audit trail, `tokenData` carries none), and an invented mask would pass for the acquirer's |
| 14| `authorizationCode` |                                                                                | stored `authorization_code`                                                       |
| 15| `rrn`               | "Use para correlacionar com o webhook `acquiring.financial_cycle`"            | stored `rrn`                                                                      |
| 16| `trackingNumber`    |                                                                                | stored `tracking_number`, absent when the acquirer named none                     |
| 17| `errors`            | may be present, `{code, msg}`                                                  | code and `msg` of every refused step of the timeline, chronological (inference)   |
| 18| `createdAt`         |                                                                                | stored `created_at`                                                               |
| 19| `updatedAt`         |                                                                                | stored `updated_at`                                                               |
| 20| `events`            | "Linha do tempo em ordem cronológica": `type` ("SALE, PREAUTH, CAPTURE, VOID, REFUND..."), `status`, `amount`, `at`, `errorCode`, `msg`. Open on `type` and `status` | `autra_payment_event`, one row per step                    |
| 21| `brandReferenceId`  |                                                                                | never: no payment here is the first sale of a recurring series ([Recurring Series](card-payments.md#recurring-series)) |

- `voidRetryable` is advisory ("vale a pena", "faz sentido"), published on the two reads and not on the void, so it does
  not bind the void route. Here the void route is wider: it reverses money a capture took, so a `CAPTURED` payment reads
  `false` and its void is answered `200`.
- `type` of a payment made before `payment_type` existed is the backfill's, read off the operation log: an
  `AUTHORIZATION` operation or a released hold makes it `PREAUTH`, anything else `SALE`. A pre-authorization the acquirer
  declined reserved nothing and backfills as `SALE`. A payment the route typed is never guessed at.
- `events[]` is recorded by the sale, pre-authorization, capture and void, on the step the acquirer took **and** on the
  one it refused. A refused step carries `errorCode` and `msg` and the `status` the payment keeps. The store requires the
  two together or neither. A reversal is a `VOID` step, never `REFUND`: this contract publishes void and no refund. A
  payment stored before `autra_payment_event` existed has an empty `events`.
- `includeRecurring` is accepted and changes nothing.
- Unreachable: `TENANT_REQUIRED` (the bearer always resolves the tenant,
  [Transport](../authentication.md#transport)), `403` (no IP allow-list,
  [Transport](../authentication.md#transport)) and `500 PAYMENT_LOOKUP_ERROR` (one store, no acquirer). A dead bearer is
  `401`.

## Payment Listing

`GET /v1/acquiring/payments`. "Lista os pagamentos (vendas e pré-autorizações) do estabelecimento em uma janela de datas,
**do mais recente para o mais antigo**." Its headline use: the open pre-authorizations
([listing endpoint description](card-payment-status.md#status-of-an-open-reservation)), "que os emissores penalizam".

| Parameter                                  | Rule                                                                                                      |
|--------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| `X-Merchant-Document` or `documentId`      | one required                                                                                              |
| `status`                                   | "Lista separada por vírgula (ex.: `ACCEPTED,CAPTURED`)" over seventeen values, unknown → `400 INVALID_STATUS` |
| `type`                                     | `SALE`, `PREAUTH`. One value, no list published                                                           |
| `from`, `to`                               | "RFC3339 ou `YYYY-MM-DD` (UTC)", a bare date "inclui o dia inteiro". `createdAt >= from` and `createdAt < to`. "Janela padrão: últimos 7 dias; máxima: 31 dias". `to` defaults to "agora", `from` to "`to` − 7 dias" |
| `page`, `limit`                            | `page` from 1, default 1, no maximum. `limit` 1–200, default 50                                           |

Envelope: `items`, `page`, `limit`, `hasMore`, and the **effective** `from` and `to` ("Janela efetivamente aplicada").
No `total` and no cursor. Items are "o mesmo formato de *Get payment*, sem `events`": nineteen properties, no
`brandReferenceId`. Failures:

- `400` `TENANT_REQUIRED`, `MISSING_DOCUMENT_ID`, `INVALID_FROM`, `INVALID_TO`, `INVALID_RANGE`, `RANGE_TOO_LARGE`
  "(> 31 dias)", `INVALID_STATUS`, `INVALID_TYPE`, `INVALID_PAGE`, `INVALID_LIMIT`.
- `403`.
- `404` `MERCHANT_NOT_FOUND`.
- `422` `INVALID_DOCUMENT`.

No `500`. `INVALID_RANGE` has no published condition. All
of this is published rule.

Simulator:

- `status` takes the seventeen and nothing else (`AutraStatus.isOneTheVendorHasPublished`, pinned by
  `AutraStatusTest`). `PRE_AUTHORIZED`, though one guide publishes it as a payment status, is `400 INVALID_STATUS`, as
  the filter's own line publishes for a value it does not name. The twelve no card
  payment here reaches ([Normalization](card-payment-status.md#normalization)) are accepted and match nothing.
- `?status=ACCEPTED&type=PREAUTH` selects exactly the open holds. `status` alone cannot, because a hold and a charged
  sale both answer `ACCEPTED`.
- The 31-day maximum is the vendor's: exactly 31 days is taken, one second more is `400 RANGE_TOO_LARGE`.
- No `to`: the present moment + 1 s, echoed as `to`, so a payment made at a frozen clock's `now` is inside
  `createdAt < to`. One second is the resolution Autra writes moments at. The default `from` is that `to` − 7 days
  (simulator decision).
- A `from` after its `to` is `400 INVALID_RANGE`, equal is an empty window (inference).
- A page past the end answers an empty `items` with `hasMore` false. `limit` 1 and 200 are echoed as asked.
- Another establishment's payments of the same run are not listed, and the bearer must have been issued for the
  establishment the document names.

## Read Screens

**Look a payment up** performs the two routes themselves (`AutraReads.DECLARED`, `kernel/spi/DeclaredRead`):

- The look-up asks for `paymentId` only and offers the card payments the chosen establishment took in the run, newest
  first, so `INVALID_PAYMENT_ID` and `PAYMENT_NOT_FOUND` stay reachable only from the wire.
- The listing asks for `from`, `to`, `status`, `type`, `page` and `limit` as text, so every refusal (`INVALID_STATUS`,
  `INVALID_TYPE`, `INVALID_FROM`, `INVALID_TO`, `INVALID_RANGE`, `RANGE_TOO_LARGE`, `INVALID_PAGE`, `INVALID_LIMIT`)
  stays reachable and `status` can be a comma-separated list.
- The establishment is the account's `documentId`, sent in `X-Merchant-Document`, declared under
  `DeclaredRead.fieldsItFillsInItself` (`AutraReads.THE_ESTABLISHMENT_IS_THE_ACCOUNTS_OWN`) and never asked for, so
  `MISSING_DOCUMENT_ID`, `INVALID_DOCUMENT` and `MERCHANT_NOT_FOUND` are reachable from the wire only.
- An answer is one row per payment, one fact per member under Autra's name: timeline steps under `events`, collected
  refusals under `errors`. An empty list, an empty object or a valueless member is drawn as answered, not dropped.
- The listing's `page`, `limit`, `hasMore`, `from` and `to` are drawn about the question, whether a payment matched or
  not, with what an empty `items` means. The look-up draws nothing about the question: Autra echoes the id as
  `paymentID`.
- The look-up declares it is never answered with nothing (Autra answers the payment, `404 PAYMENT_NOT_FOUND` or
  `400 INVALID_PAYMENT_ID`), so the screen prints what it answers instead.

The rail's **Read back** tab (`extensions/autra/read-back.html`):

- prints the establishment's card payments newest first with every listing property the payment has a value for,
  `errors` excepted (refusals are printed on their timeline steps), each one's `events`, and a panel of the
  pre-authorizations still open. A captured hold leaves the panel: `voidRetryable` reads `false` and the API query
  excludes it too.
- reads the state the two routes answer from, through the kernel SPI's provider-neutral `objects` and `state`, and
  performs neither route. It has no form control and documents no query parameter of its own.
- links each payment to the Payments screen and the audit trail.
