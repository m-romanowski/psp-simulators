# Payment Lookup and Listing

Both reads are read-only, "nunca chama o adquirente". Card has a lookup; Pix does not.

Common to both:

- Merchant document required: header `X-Merchant-Document` ("**Preferido**: mantém o documento fora da URL e dos logs
  de acesso") or query `documentId`; "Um dos dois (header ou `documentId`) é obrigatório."
- `MERCHANT_NOT_FOUND` is answered at `404` and **not** at `autra.merchant-not-found-status`. That setting reproduces a
  vendor ambiguity — the code is published at `403`, `404` and `422` across the surface — and these two read routes
  publish one status for it.
- `INVALID_DOCUMENT` is answered to a document that is not digits only or is longer than the 32 characters the store
  holds, which is the shape account configuration already enforces. The vendor also runs the CPF and CNPJ check digits;
  this simulator does not, because an account here is configured with any digits-only document and a check-digit rule
  would refuse the very merchants a run holds (simulator decision).
- The published API view under `src/main/resources/static/openapi` names **none of the query parameters or the
  header**. It derives `parameters` from `@PathVariable` and `@RequestParam` alone, and a provider route of this build
  binds neither: it reads the servlet request, so the vendor's own wire format stays out of the records this build
  describes. The lookup therefore publishes its path parameter and nothing else, and the listing publishes no
  parameters at all, while serving seven query parameters and a header, every one of which selects the answer. That is
  a **blind spot of the convention and not a statement that the routes take no parameters**; the parameters are
  specified here.

## Payment Lookup

`GET /v1/acquiring/payments/{paymentId}`. "Somente leitura — nunca chama o adquirente." A read takes no scenario
decision, records no keyed exchange and changes nothing a later read would see, so it is the one acquiring route here
that never needs the establishment to be ready to transact.

"O pagamento só é devolvido se pertencer ao mesmo tenant **e** ao mesmo estabelecimento informado, caso contrário a
resposta é `404 PAYMENT_NOT_FOUND`."

The vendor publishes the shape and **no example of it**, so the block below is this contract's illustration rather than
a publication: the values are made up. The schema's own order has `errors` after `trackingNumber` and
`brandReferenceId` last, which the block leaves out. `nsu` is **not** among the properties; `trackingNumber` is, and
carries no description on this page — the sentence that cross-references this route as `{paymentID}` is on the sale, the
pre-authorization and the capture pages and not on this one
([The Acquirer's Transaction Identifier](identifiers.md#the-acquirers-transaction-identifier)).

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
  "trackingNumber": "",
  "createdAt": "2026-07-27T22:18:42Z",
  "updatedAt": "2026-07-27T22:20:10Z",
  "events": [
    { "type": "PREAUTH", "status": "ACCEPTED", "amount": 500.00, "at": "2026-07-27T22:18:42Z" },
    { "type": "CAPTURE", "status": "CAPTURED", "amount": 500.00, "at": "2026-07-27T22:20:10Z" }
  ]
}
```

| Field               | Published rule                                                                                                                 |
|---------------------|--------------------------------------------------------------------------------------------------------------------------------|
| `type`              | `SALE` or `PREAUTH`; "`PREAUTH` permanece mesmo após captura"                                                                  |
| `voidRetryable`     | "vale a pena chamar *Void payment* agora?"; true "quando ainda faz sentido chamar o void (reserva/venda ativa)", false "quando já foi cancelado, capturado, liquidado ou nunca reservou valor" |
| `transactionType`   | "`CREDIT`, `DEBIT` ou `PRE_AUTHORIZATION` (marcador de pré-autorização)"                                                       |
| `transactionMethod` | `CARD` or `TOKEN`                                                                                                              |
| `refundedAmount`    | "Soma já devolvida via void/refund"; the only total besides `amount`                                                           |
| `rrn`               | "Use para correlacionar com o webhook `acquiring.financial_cycle`"                                                              |
| `errors[]`          | may be present, `{code, msg}`                                                                                                  |
| `events[]`          | "Linha do tempo em ordem cronológica": `type` ("SALE, PREAUTH, CAPTURE, VOID, REFUND..."), `status`, `amount`, `at`, `errorCode`, `msg`; open on `type` and `status` |

No `capturedAmount` or `voidedAmount` exists. The `200` schema declares **no `required` array at all**, so no property
is published as guaranteed (published rule). Failures: `400` `INVALID_PAYMENT_ID`, `TENANT_REQUIRED`,
`MISSING_DOCUMENT_ID`; `403`; `404` `PAYMENT_NOT_FOUND` "(inexistente, de outro tenant ou de outro estabelecimento)" or
`MERCHANT_NOT_FOUND`; `422` `INVALID_DOCUMENT` "documento não é CPF/CNPJ válido"; `500` `PAYMENT_LOOKUP_ERROR`.
"Diferente de capture e void, esta rota não exige que o estabelecimento esteja pronto para transacionar." `403` names no
code at all, unlike every other failure of this page, and only the `500` declares a response body schema — the codes of
`400`, `403`, `404` and `422` live in the prose of their descriptions (published rule).

What this simulator answers, property by property, in the vendor's own declared order:

| # | Property            | Answered from                                                                                 |
|---|---------------------|-----------------------------------------------------------------------------------------------|
| 1 | `paymentID`         | the stored `payment_id`, capital `D`, where the path parameter is `paymentId`                   |
| 2 | `orderId`           | the stored `order_id`, absent when the call that made the payment sent none                     |
| 3 | `type`              | the stored `payment_type`, `SALE` or `PREAUTH`, set when the payment is made                    |
| 4 | `status`            | the stored `native_status`                                                                      |
| 5 | `voidRetryable`     | the published rule: an active reservation or an active sale, and value left to return. **Not** the predicate the void route admits a call by — see below |
| 6 | `amount`            | the stored `amount`                                                                             |
| 7 | `refundedAmount`    | the operation log's refunded total, `0` when nothing was returned                               |
| 8 | `currency`          | the stored `currency`                                                                           |
| 9 | `documentId`        | the stored `document_id`                                                                        |
| 10| `transactionType`   | the stored `transaction_type`                                                                   |
| 11| `transactionMethod` | `TOKEN` when the payment names a slug, `CARD` when it names neither (inference)                 |
| 12| `installments`      | the stored `installments`                                                                       |
| 13| `maskedCard`        | **never answered**; the only published property of this read this simulator cannot answer       |
| 14| `authorizationCode` | the stored `authorization_code`                                                                 |
| 15| `rrn`               | the stored `rrn`                                                                                |
| 16| `trackingNumber`    | the stored `tracking_number`, absent when the acquirer named none                                |
| 17| `errors`            | the code and `msg` of every step of the timeline that was refused, chronological (inference)    |
| 18| `createdAt`         | the stored `created_at`                                                                         |
| 19| `updatedAt`         | the stored `updated_at`                                                                         |
| 20| `events`            | `autra_payment_event`, one row per step                                                         |
| 21| `brandReferenceId`  | never answered, because no payment here is the first sale of a recurring series; real autra would omit it on these payments too |

- **`maskedCard`** is declared a bare `{"type": "string"}` at every schema site, with no description, example, format or
  pattern anywhere; and this simulator keeps no card number on a payment at all, because the sale's `card` member is
  redacted out of the audit trail by design and the `tokenData` path never sees a number. A mask invented over digits
  this build does not hold would put a made-up value where a reader expects the acquirer's, so the property is absent
  instead, never empty. The `200` schema marks nothing required, so absence is inside the published contract.
- **`type` of an older payment**: a payment made before `payment_type` existed carries the type the backfill gave it,
  read off the **operation log**: a payment holding an `AUTHORIZATION` operation, or one whose hold was released, is a
  `PREAUTH`; everything else is a `SALE`. The backfill does not read the status, because a sale reversed in part reads
  `PARTIALLY_VOIDED` with no authorization ever taken and a status-reading backfill would type it a pre-authorization.
  The one shape it cannot tell apart is a **pre-authorization the acquirer declined**: it reserved nothing, so it holds
  no authorization operation and nothing else in the old shape distinguishes it from a declined sale, and it backfills
  as `SALE`. A
  payment the route typed is never guessed at.
- **`voidRetryable`** follows the published rule and not this simulator's own void route, and the two differ. The flag is
  answered as `AutraPayment.isAReservationOrSaleNothingHasClosed()` — a hold nothing has closed, or a sale the acquirer
  accepted — and value left to return, which maps the vendor's two positive cases and its "nunca reservou valor" onto
  this contract's own statuses: `CAPTURED`, `VOIDED`, `PARTIALLY_VOIDED`, `DECLINED`, a released hold and a zero-amount
  sale all read `false`. **This simulator's void route is wider than that flag.** It admits a reversal of money a
  capture already took, so a `CAPTURED` payment reads `voidRetryable` `false` and a void of it is nevertheless answered
  `200`. The vendor's wording is advisory — "vale a pena", "faz sentido" — and it publishes the flag on the two read
  addresses and on the void address nowhere, so it never binds the flag to what the void route admits.
- **`brandReferenceId`** is absent as a **consequence** of recurring series not being served
  ([Recurring Series](card-payments.md#recurring-series)). `includeRecurring` is accepted and changes nothing, for the
  same reason; refusing a published parameter would be the visible difference.
- **`events[]`** is a timeline this simulator records itself, one row per step, written by the sale, the
  pre-authorization, the capture and the void, on the step the acquirer took **and** on the step it refused. A refused
  step carries `errorCode` and `msg` and the `status` the payment keeps rather than a new one; the store enforces that
  the two halves of a refusal are both present or both absent. A reversal is a `VOID` step and never a `REFUND` one,
  because this contract publishes void and no refund. A payment stored before `autra_payment_event` existed has an
  empty `events`: no step is synthesised for a payment whose steps were never recorded.
- **Unreachable**: `TENANT_REQUIRED`, `403` and `500 PAYMENT_LOOKUP_ERROR`. The tenant is always resolved
  ([Test-run resolution](../../../core/README.md#test-run-resolution)); there is no IP allow-list
  ([Transport](../authentication.md#transport)); and the read touches one store and no acquirer, so no published
  failure of it can occur. A dead bearer is `401`, as on every route here.

## Payment Listing

`GET /v1/acquiring/payments`. "Lista os pagamentos (vendas e pré-autorizações) do estabelecimento em uma janela de datas,
**do mais recente para o mais antigo**." "Caso de uso principal: descobrir **quais pré-autorizações ainda estão
abertas** (`?status=ACCEPTED&type=PREAUTH`) para cancelá-las via *Void payment* ... que os emissores penalizam."

| Parameter                                  | Rule                                                                                                      |
|--------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| `X-Merchant-Document` or `documentId`      | one required; the header is "**Preferido**". A call that sends both is read by the header (simulator decision) |
| `status`                                   | "Lista separada por vírgula (ex.: `ACCEPTED,CAPTURED`)" over seventeen values; unknown → `400 INVALID_STATUS` |
| `type`                                     | `SALE`, `PREAUTH`; one value, no comma-separated list published                                            |
| `from`, `to`                               | "RFC3339 ou `YYYY-MM-DD` (UTC)", a bare date "inclui o dia inteiro", matched `createdAt >= from` and `createdAt < to` so `to` is exclusive; "Janela padrão: últimos 7 dias; máxima: 31 dias"; `to` defaults to "agora" and `from` to "`to` − 7 dias" |
| `page`, `limit`                            | `page` from 1, default 1, no maximum published; `limit` 1–200, default 50                                  |

Envelope: `items`, `page`, `limit`, `hasMore`, and the **effective** `from` and `to` — "Janela efetivamente aplicada".
Page-based: the vendor publishes no `total` and no cursor, and remarks on the absence of a total. Items are "o mesmo
formato de *Get payment*, sem `events`", with `paymentID`, so nineteen properties and no `brandReferenceId` either.
Failures: `400` `TENANT_REQUIRED`, `MISSING_DOCUMENT_ID`, `INVALID_FROM`, `INVALID_TO`, `INVALID_RANGE`,
`RANGE_TOO_LARGE` "(> 31 dias)", `INVALID_STATUS`, `INVALID_TYPE`, `INVALID_PAGE`, `INVALID_LIMIT`; `403`; `404`
`MERCHANT_NOT_FOUND`; `422` `INVALID_DOCUMENT`. No `500` on this page. `INVALID_RANGE` carries no published condition;
only `RANGE_TOO_LARGE` does. All of the above is published rule.

The **31-day maximum is the vendor's own number**, published twice — in the endpoint description and beside
`RANGE_TOO_LARGE` — and is not this simulator's bound. A window of exactly 31 days is taken; one second more is
`400 RANGE_TOO_LARGE`.

Simulator:

- `status` takes the seventeen values and **nothing else**, which is exactly `AutraStatus.isOneTheVendorHasPublished`,
  whose seventeen are pinned against literals by `AutraStatusTest`. `PRE_AUTHORIZED` is not among them and is refused
  `400 INVALID_STATUS`, the rule the vendor publishes on the same line for a value it does not name, although the
  vendor's guide publishes `PRE_AUTHORIZED` as a payment status elsewhere. Accepting it would be an eighteenth value of
  this simulator's own invention answering `200` where Autra answers `400`, a difference a client could use to tell
  the simulator from the real thing (simulator decision).
- The vendor's own published query for its headline use case, `?status=ACCEPTED&type=PREAUTH`, selects exactly the open
  holds here. An open reservation and a charged sale both answer `ACCEPTED`, so `status` alone cannot separate them and
  `type` is what does.
- The twelve of the seventeen no card payment of this simulator ever reaches
  ([Normalization](card-payment-status.md#normalization)) are accepted rather than refused, because the real API accepts
  them and refusing a published value would be the visible difference; a filter naming only those matches nothing.
- A call that names **no** `to` is given the present moment **plus one second** as the effective end, and the answer
  says so. The vendor's "agora" is read against a clock that always advances, so a payment created a moment earlier is
  inside `createdAt < to`; this simulator lets a tester freeze the clock, and a frozen `to` equal to `now` would put
  every payment that run had just made exactly on the exclusive boundary and answer an empty list. One second is the
  resolution provider autra writes a moment at (simulator decision). The effective `from` stays the published `to` − 7
  days, so the default window is exactly seven days wide.
- A `from` **after** its `to` is `400 INVALID_RANGE`; a `from` equal to its `to` is admitted and answers an empty
  listing, an empty window rather than an impossible one. The vendor publishes no condition for `INVALID_RANGE`, so this
  split is an inference.
- The store answers every payment of the establishment, newest first, in one statement that carries no condition of its
  own, and the window, the status list, the type and the page are applied in `ListPayments`. A test run holds the
  payments one test made, so the work is the same either way, and a decision taken there is measured by the mutation
  gate where a decision inside a JDBC adapter is not (simulator decision).
- `page` has no published maximum, so a page past the end answers an empty `items` with `hasMore` false rather than a
  refusal. `limit` 200 and `limit` 1 are both answered back as the value asked for.
- A payment of another establishment of the same test run is not in the listing, and the bearer must have been issued
  for the establishment the document names.

## Read Screens

**Look a payment up** performs the two routes themselves (`AutraReads.DECLARED`, `kernel/spi/DeclaredRead`):

- The look-up asks for `paymentId` alone and offers the card payments the chosen establishment has taken in the run,
  newest first, so no identifier is typed.
- The listing asks for `from`, `to`, `status`, `type`, `page` and `limit` as text, because a value this route refuses
  has to reach it to come back as `INVALID_STATUS`, `INVALID_TYPE`, `INVALID_FROM`, `INVALID_TO`, `INVALID_RANGE`,
  `RANGE_TOO_LARGE`, `INVALID_PAGE` or `INVALID_LIMIT`, and because `status` is a comma-separated list that no list of
  single values could offer.
- The establishment is the account's `documentId`, sent in `X-Merchant-Document`, which both reads declare under
  `DeclaredRead.fieldsItFillsInItself` with the sentence saying where the value comes from
  (`AutraReads.THE_ESTABLISHMENT_IS_THE_ACCOUNTS_OWN`), because a field the simulator fills in is one the port refuses
  to also ask a tester for. So `MISSING_DOCUMENT_ID`, `INVALID_DOCUMENT` and `MERCHANT_NOT_FOUND` are reachable from
  the wire alone, and so are `INVALID_PAYMENT_ID` and `PAYMENT_NOT_FOUND`, because the one field the look-up asks for
  offers identifiers this run holds and nothing else.
- An answer is one row per payment, one fact per member, under the name autra answers it under: a step of the timeline
  is answered under `events` as the list of objects autra nests there, and a collected refusal under `errors`, so no
  fact is named after a member and the place that member was answered in. A member answered as an empty list, as an
  object with no member of its own, or with no value at all is drawn as the answer autra gave rather than dropped,
  because a fact missing from a row reads as a member autra never answered.
- The listing's `page`, `limit`, `hasMore`, `from` and `to` are answered about the question rather than as a payment of
  the establishment, whether a payment matched or not, so a tester whose window matched nothing reads both the window
  autra applied and the sentence saying what an empty `items` means. The look-up answers nothing of its own about the
  question, because autra reads the identifier back inside the payment under `paymentID`.
- The look-up declares that it is never answered with nothing at all: autra answers the whole payment or refuses the
  call, `PAYMENT_NOT_FOUND` at 404 and `INVALID_PAYMENT_ID` at 400, so the screen prints what it answers in place of
  nothing where the listing prints what an empty `items` means. A read that cannot answer nothing and answers no row
  anyway is refused by the port.

The rail's **Read back** tab, the contributed screen `extensions/autra/read-back.html`:

- prints the establishment's card payments newest first with every property the listing answers that the payment has a
  value for — `errors` excepted, whose refusals are printed on the steps of the timeline they happened on — the
  timeline each one answers under `events`, and a panel of the pre-authorizations still open, which is what the vendor
  publishes the listing for. A captured hold leaves that panel, because `voidRetryable` reads `false` once a capture
  has taken the money and the API query the panel names excludes it too.
- reads the same state the two routes answer from, through the provider-neutral `objects` and `state` of the kernel
  SPI, and performs neither route: it is the whole run at a glance with no form to fill in, where **Look a payment up**
  is one question answered.
- documents no query parameter of its own, because each one is documented beside the field a tester types it into.
- links each payment to the Payments screen, where a read is paged, and to the audit trail. It holds no form control.
