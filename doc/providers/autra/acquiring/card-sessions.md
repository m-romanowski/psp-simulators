# Card Sessions and the Hosted Card Page

## Card Session Creation

`POST /v1/acquiring/card-sessions`

Request: `documentId`, required, the **merchant's**: "CPF ou CNPJ do merchant dono da sessão (somente dígitos) — não é
o documento do portador."

```json
{
  "documentId": "12345678000190"
}
```

Response (published example):

```json
{
  "hostedCardSessionId": "03294670-67f0-4dca-a121-cf0e0fb2a92f",
  "hostedCardUrl": "https://cards.autra.io/tokenize/sessions/03294670-67f0-4dca-a121-cf0e0fb2a92f#token=...",
  "expiresAt": "2026-07-27T22:41:13Z"
}
```

- `hostedCardUrl`: "Curta duração e uso único"; SDK: "hostedCardUrl is short-lived and single-use — mint one per
  attempt."
- `expiresAt`: always present, RFC 3339 UTC with `Z`, "É a criação mais 15 minutos (TTL)." **The only numeric TTL Autra
  publishes** in this surface; imitated and enforced by the store (`autra_card_session`).
- "Server-to-server: chame do seu backend com o access token, nunca do app. O IP do backend precisa estar na allow-list
  do tenant (senão `403`)."
- "After `expiresAt` the session no longer loads — create a new one."
- Failures: `400` invalid body or missing `documentId`, `403` tenant or IP, `404` merchant not found, `409`
  `ACQUIRING_NOT_READY` "Merchant não está pronto para adquirência", `422` invalid CPF/CNPJ.
- No webhook covers tokenization: "Domínios suportados" lists nine domains, none for it.

### SDK Result

`AutraCardTokenizedResult` ("Callback data"; names complete, types unpublished):

```json
{
  "slugStoredCard": "stored-card-slug",
  "slugToken": "token-slug",
  "tokenExpirationDate": "122030",
  "brand": "VISA",
  "first4": "4111",
  "last4": "1111",
  "expirationMonth": 12,
  "expirationYear": 2030,
  "nickname": "Personal Visa",
  "requestId": "sdk-request-1"
}
```

| Field                 | Published gloss                                                        | Notes                                                                                |
|-----------------------|------------------------------------------------------------------------|--------------------------------------------------------------------------------------|
| `slugStoredCard`      | "Reference your backend uses to charge the card later"                 | pre-authorization schema: "Cartão armazenado — expira junto com o cartão físico"     |
| `slugToken`           | "Single-use token reference"                                           | pre-authorization schema: "Network token — preferir quando disponível"               |
| `tokenExpirationDate` | "Expiration of the token reference"                                    | `MMAAAA` is an inference from `card.expirationDate` ("Formato MMAAAA, sem barra", `122028`) |
| `first4`, `last4`     | BIN prefix and final four, PCI-safe                                    |                                                                                      |
| `nickname`            | "an optional alias the cardholder types on the hosted page", "Empty/absent if left blank" |                                                                   |
| `requestId`           | "Correlation id for support"                                           |                                                                                      |
| `expirationMonth`, `expirationYear`, `brand` | —                                               | integer and uppercase network name are inferences                                    |

The two pages disagree on which slug to prefer for a repeat charge; the simulator follows the pre-authorization schema
(`slugToken`), the page describing the charging endpoint. Autra publishes the slugs' origin three ways (initialize and
`tokenize-card`; `tokenize-card`; the SDK's `onSuccess`); the payer step mints both.

SDK error object (closed: "The table below is the **complete** set of `code` values."): `{ code, message, requestId?,
retryable? }`, codes `configuration_error`, `token_expired`, `message_origin_rejected`, `message_invalid`,
`validation_error`, `tokenization_failed`. "When `retryable` is `true`, create a **new** session and retry."

### Simulator

- the session is its own provider object with **no amount and no currency**,
- `documentId` comes from the account; `nickname` from the create body, because the card page does not ask for it,
- `hostedCardUrl` is `{simulator.public-base-url}/tokenize/sessions/{hostedCardSessionId}?token=<24 hex>`, served by
  this simulator; only the create answer carries it: no screen, `/state` or audit row of autra names it,
- statuses are the simulator's (Autra publishes none) and are not in the payment status vocabulary:

  | Session status | Normalized   |
  |----------------|--------------|
  | `PENDING`      | `PROCESSING` |
  | `TOKENIZED`    | `SUCCEEDED`  |
  | `EXPIRED`      | `CANCELLED`  |

- `409 ACQUIRING_NOT_READY` and the CPF/CNPJ `422` have no producer,
- `card-add-success` and `card-add-failed` expand onto this endpoint; `card-add-callback-delayed` is not expressible,
  because Autra publishes no tokenization webhook,
- NUL in `nickname`: [Amounts and Field Formats](identifiers.md#amounts-and-field-formats).

### Payer Step

The hosted card page ([Hosted Card Page](#hosted-card-page)) or
`POST /__simulator/autra/hosted/{hostedCardSessionId}/complete` (also on the Payments screen), with the same effect.
Autra publishes no test card ("request them from Autra"); the payer step offers the SDK example's card (`VISA`,
`4111`/`1111`, 12/2030, alias `published-4111`) plus every payment-method fixture of the run.

| Completion           | Result                                                                                                   |
|----------------------|----------------------------------------------------------------------------------------------------------|
| `PAID`               | `TOKENIZED`, recording `slugToken`, `slugStoredCard`, `tokenExpirationDate`, `brand`, `first4`, `last4` |
| `ABANDONED`          | `EXPIRED`                                                                                                |
| `DECLINED`           | refused: no SDK error code is a session state, and a card page charges nothing                           |
| past `expiresAt`     | refused; the session becomes `EXPIRED`                                                                   |
| second completion    | refused ("uso único")                                                                                    |

- Slugs are minted as uppercase hex (Autra prints only placeholders: `"token-slug"`, `"stored-card-slug"`,
  `slug-token-abc`, `slug-stored-card-xyz`). A fixture's `providerIds.token` and `providerIds.paymentMethodId` are
  handed back unchanged when present.
- A seeded fixture holds no card number, so its session names `last4` and no `first4`.
- `requestId` is not carried.

### Tokenize Card

`POST /v1/acquiring/tokenize-card` (body `{ "documentId": ... }`, the **cardholder's**, "CPF ou CNPJ do portador") has
no `200` schema, only "Cartão tokenizado"; "A tokenização real acontece no **lado do cliente** com o SDK Dock — esta rota
da Autra **prepara a sessão** para a tokenização." **Not served.**

## Hosted Card Page

`GET /tokenize/sessions/{hostedCardSessionId}?token=<token>` and `POST /tokenize/sessions/{hostedCardSessionId}`: the
page `hostedCardUrl` names, opened by a shop's webview.

Published ([Card Session Creation](#card-session-creation)): origin `https://cards.autra.io`, path
`/tokenize/sessions/{hostedCardSessionId}`, token after `#token=`; single use; "After `expiresAt` the session no longer
loads"; `nickname` is typed on the page; the app receives `AutraCardTokenizedResult` or an SDK error from the SDK.
Unpublished: the page's transport to the SDK, any redirect, any read of a card session.

| Request                                                             | Answer                                                                                          |
|---------------------------------------------------------------------|-------------------------------------------------------------------------------------------------|
| `GET`, session waiting                                              | `200`: `card` select of the run's aliases; buttons `outcome=PAID` "Save this card", `outcome=ABANDONED` "Leave without saving" |
| `POST` `token`, `outcome=PAID`, `card=<alias>`                      | `200`; `TOKENIZED`; `AutraCardTokenizedResult` JSON in `<pre id="autra-card-tokenized-result">` |
| `POST` `outcome=ABANDONED`                                          | `200`; `EXPIRED`                                                                                |
| `POST` other or no outcome, alias not offered                       | `422` with the refusal; session unchanged                                                       |
| `GET` of a session tokenized, expired or past `expiresAt`           | `410` with the reason                                                                           |
| `POST` to such a session                                            | `422` with the reason                                                                           |
| unknown `token`, or another session's token                         | `404`; nothing changed                                                                          |

- Every answer carrying the page carries `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: no-referrer` and `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline';
  form-action 'self'`, in that order (simulator decision): the page is one self-contained document with inline style,
  no script and no external resource, and its form is posted to this origin.
- A page `POST` has the control completion's effect. The audit trail records it at the page's path, without the token,
  under the session's run with `OBJECT_CORRELATION`. A `POST`
  with an unknown token is recorded the same way, `404` naming no session, under the run its `testRunId` query
  parameter names, or `UNKNOWN`, with no rule. A `GET` is not recorded.
- The page answers html, so a `5xx` there is bodyless ([5xx](errors.md#5xx)).

Simulator decisions (inference):

- token in the query, not the fragment: a fragment never reaches a server and the page runs no script,
- the test run is resolved from the token, unique across runs by index; `hostedCardSessionId` is unique only per run.
  Rows stored before the column get their URL's token, else a random one,
- a card is picked by alias from the [Payer Step](#payer-step) list, never typed,
- the result is printed on the page, with no redirect,
- no `nickname` field: a completion carries none,
- no merchant credential and no card number on the page.

## Fixtures

A fixture names a stored card by `providerIds.token` (`tokenData.slugToken`) and `providerIds.paymentMethodId`
(`tokenData.slugStoredCard`), at least one of the two, as the [Payer Step](#payer-step) hands them back. Nothing is
stored provider-side. `customerId` is refused, and only `type` `card` is accepted (`AutraFixtureCards`; core rules:
[Fixtures](../../../core/fixtures-and-personas.md#fixtures)).

## Seeded Personas

One persona per intent, each seeding one stored card (`AutraPersonas`). Core rules:
[Seeded Personas](../../../core/fixtures-and-personas.md#seeded-personas).

| Persona                                             | Intent                                      | Writes                            |
|-----------------------------------------------------|---------------------------------------------|-----------------------------------|
| `autra-br-card-payer-that-succeeds`                 | `a-saved-card-that-succeeds`                | `preauth-success-capture-success` |
| `autra-br-card-payer-that-is-declined`              | `a-saved-card-that-is-declined`             | `preauth-success-capture-decline` |
| `autra-br-card-payer-whose-capture-answer-is-lost`  | `a-saved-card-whose-capture-answer-is-lost` | `capture-accepted-response-lost`  |

| What it seeds                   | Value                                                                                                             |
|---------------------------------|-------------------------------------------------------------------------------------------------------------------|
| `alias`                         | the persona's own name                                                                                            |
| `ownerId`                       | `a-payer-autra-holds-slugs-for` (`AutraPersonas.THE_OWNER`)                                                       |
| `type`                          | `card`                                                                                                            |
| `providerIds.token`             | `tokenData.slugToken`                                                                                             |
| `providerIds.paymentMethodId`   | `tokenData.slugStoredCard`                                                                                        |
| both slugs                      | 16 uppercase hex characters each, minted by `TokenizeOnTheHostedPage.aSlug` as the hosted card page mints them (`AutraPersonas.HOW_THE_SLUGS_ARE_MINTED`) |
| `brand` / `last4`               | `VISA` / `1111`, from the `AutraCardTokenizedResult` example                                                      |
| `expMonth` / `expYear`          | `12` / `2030`, from the same example                                                                              |
| `funding`                       | `unpublished`: Autra publishes no test cards (`AutraPayerCards.AUTRA_PUBLISHES_NO_TEST_CARDS`)                     |

Each persona mints a fresh pair of slugs, so seeding one does not claim the ids another needs.
