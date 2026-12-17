# Autra Simulator Contract

The vendor contract for Autra and what this simulator answers on each route. One provider id, `autra`, serves two product
lines with one OAuth endpoint and one credential:

- **Acquiring**: hosted card sessions, the acquiring session, direct sale with a tokenized card, pre-authorization with
  capture and void, payment lookup and listing, Pix Checkout and acquiring webhooks.
- **Pix Banking**: account configuration, EVP keys, immediate charges, received payments, reversals and webhook
  subscriptions.

The acquirer behind Autra is Dock ("**Provedor adquirente:** Dock. Você não fala com o adquirente — só com a API da
Autra."), and several irregular acquiring shapes are Dock's, passed through.

Each statement names its evidence class ([Evidence Classes](../../core/README.md#evidence-classes)). **No statement
rests on a live probe except one** ([Payment Initialize](acquiring/card-payments.md#payment-initialize)): a tenant of
either environment is released only "exclusivamente por meio do canal oficial", "após validação do contexto da
parceria", with an allow-listed IP, and there is no self-serve signup.

| Question                                                                       | File                                                                  |
|--------------------------------------------------------------------------------|-----------------------------------------------------------------------|
| Base URL, OAuth token, bearer, what a `401` or `403` means                     | [authentication.md](authentication.md)                                |
| Card sessions, the hosted card page, sale, pre-authorization, capture, void     | [acquiring/](acquiring/README.md)                                     |
| Card payment status, lookup, listing, Pix Checkout, acquiring webhooks, errors | [acquiring/](acquiring/README.md)                                     |
| Pix Banking account, EVP keys, charges, received payments, reversals, webhooks | [pix-banking/](pix-banking/README.md)                                 |

## Acquiring Routes

| Route                                                  | What the simulator does                                                                                     | Key deviations                                                                                                                                            | File                                                                  |
|--------------------------------------------------------|-------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------|
| `POST /v1/oauth/token`                                 | Basic credential, `grant_type` query; camelCase body; `400 {"error": ...}` on failure                        | `autra.oauth-failure` and `autra.oauth-field-casing` reach the guide's `401 invalid_client` and snake_case                                                | [OAuth](authentication.md#oauth)                                      |
| `POST /v1/acquiring/card-sessions`                     | session with a 15-minute `expiresAt`; `hostedCardUrl` is this simulator's card page                         | `nickname` collected here; session statuses are the simulator's; `409 ACQUIRING_NOT_READY` and the CPF/CNPJ `422` unreachable                             | [Card Session Creation](acquiring/card-sessions.md#card-session-creation) |
| `GET`/`POST /tokenize/sessions/{hostedCardSessionId}`  | the hosted card page: the payer picks a card by alias and saves it, or leaves                               | token in the query, not the fragment; no card number typed; the result is printed on the page, not posted to an SDK                                       | [Hosted Card Page](acquiring/card-sessions.md#hosted-card-page)       |
| `POST /v1/acquiring/payments/initialize`               | `{"transactionalToken"}`                                                                                    | takes the **merchant's** `documentId` (live probe), not the cardholder's; the token never expires and is not consumed                                     | [Payment Initialize](acquiring/card-payments.md#payment-initialize)   |
| `POST /v1/acquiring/payments`                          | the off-session sale; `CREDIT` or `DEBIT`; decline answer per `autra.sale-decline-status`                    | `tokenData` naming no slug refused `400`, naming no card of the run `422 TOKEN_NOT_AVAILABLE`; zero accepted, negative refused                            | [Direct Sale](acquiring/card-payments.md#direct-sale-with-tokenized-card) |
| `POST /v1/acquiring/payments/pre-authorization`        | `ACCEPTED` hold; `orderId` claimed before the acquirer                                                      | request shape per `autra.pre-authorization-request-shape`                                                                                                 | [Pre-Authorization](acquiring/card-payments.md#pre-authorization)     |
| `POST /v1/acquiring/payments/{paymentId}/capture`      | `CAPTURED`; requires `transactionalToken` and `documentId` (inference)                                      | response body inferred                                                                                                                                    | [Capture](acquiring/card-payments.md#capture-pre-authorization)       |
| `POST /v1/acquiring/payments/{paymentId}/void`         | releases a hold, reverses a sale or capture, in full or in part                                              | body per `autra.void-request-shape`; a hold is released whole only; never `REFUND_PENDING`                                                                | [Void](acquiring/card-payments.md#void-and-cancellation)              |
| `GET /v1/acquiring/payments/{paymentId}`               | the payment and the timeline of its steps, read-only, from the wire or the **Look a payment up** screen     | `maskedCard` and `brandReferenceId` never answered; `TENANT_REQUIRED`, `403` and `500 PAYMENT_LOOKUP_ERROR` unreachable; `MERCHANT_NOT_FOUND` at `404` and not at `autra.merchant-not-found-status` | [Payment Lookup](acquiring/payment-reads.md#payment-lookup)           |
| `GET /v1/acquiring/payments`                           | the establishment's payments in a date window, newest first, page-based, from the wire or the **Look a payment up** screen | `status` takes the seventeen and nothing else; a `to` the call does not name passes the present moment; `INVALID_DOCUMENT` is a shape check and not the CPF/CNPJ check digits | [Payment Listing](acquiring/payment-reads.md#payment-listing)         |
| `POST /v1/acquiring/pix/initialize`                    | `{"code": "ACCEPTED", "transactionalToken"}`                                                                | `code` is a constant                                                                                                                                      | [Initialize Pix Session](acquiring/pix-checkout.md#initialize-pix-session) |
| `POST /v1/acquiring/pix/checkout`                      | `PENDING` Pix, QR lives 5 minutes; completed through the payer step                                         | `qrCode` is not a valid BR Code; `403` code `UNAUTHORIZED` is an inference; `amount` must be above zero                                                   | [Create Pix Checkout](acquiring/pix-checkout.md#create-pix-checkout)  |
| acquiring webhooks                                     | `acquiring.financial_transaction` and `acquiring.payout` for Pix, published retry plan                      | signed per attempt with the current tenant secret, unsigned without one, no card webhooks                                                                 | [Acquiring Webhooks](acquiring/webhooks.md)                           |
| `POST /v1/acquiring/tokenize-card`                     | **not served**: its `200` has no schema                                                                     |                                                                                                                                                           | [Tokenize Card](acquiring/card-sessions.md#tokenize-card)             |

## Pix Banking Routes

| Route                                                  | File                                                                  |
|--------------------------------------------------------|-----------------------------------------------------------------------|
| `GET`/`POST /v1/banking/accounts/{accountId}/pix-keys` | [EVP Keys](pix-banking/account-setup.md#evp-keys)                     |
| `POST /v1/banking/pix/charges/immediate`               | [Immediate Charges](pix-banking/charges.md#immediate-charges)         |
| `GET /v1/banking/pix/charges/{id}`                     | [Immediate Charges](pix-banking/charges.md#immediate-charges)         |
| `GET`/`POST /autra/pix-banking/pay`                    | [Payer Webview](pix-banking/charges.md#payer-webview)                 |
| `POST /v1/banking/pix/reversals`                       | [Pix Banking Reversals](pix-banking/reversals.md)                     |
| `GET /v1/banking/pix/reversals/{id}`, `GET /v1/banking/pix/reversals` | [Reads](pix-banking/reversals.md#reads)                |
| `PUT /v1/banking/webhooks/{domain}`                    | [Pix Banking Webhook Subscription](pix-banking/webhooks.md)           |
| any other `/v1/banking` route                          | [The /v1/banking Namespace](pix-banking/README.md#the-v1banking-namespace) |

## Simulator Routes and Screens

| Route or screen                                                        | File                                                                  |
|------------------------------------------------------------------------|-----------------------------------------------------------------------|
| `PUT /__simulator/autra/config`                                        | [Account Configuration](pix-banking/account-setup.md#account-configuration) |
| `GET`/`POST /__simulator/autra/accounts/{accountId}/setup[/{step}]`    | [One-Time Setup](pix-banking/account-setup.md#one-time-setup)         |
| `GET /__simulator/autra/accounts/{accountId}/balance`                  | [Received Payments](pix-banking/charges.md#received-payments)         |
| `POST /__simulator/autra/originations`                                 | [charges](pix-banking/charges.md#control-ui-and-scenarios), [reversals](pix-banking/reversals.md#control-and-ui) |
| `POST /__simulator/autra/hosted/{id}/complete`                         | [card session](acquiring/card-sessions.md#payer-step), [Pix Checkout](acquiring/pix-checkout.md#simulator) |
| `POST /__simulator/autra/objects/{pixId}/follow-ups/settle`            | [Create Pix Checkout](acquiring/pix-checkout.md#simulator)            |
| `GET /__simulator/autra/webhooks`                                      | [Compatibility Checks](pix-banking/README.md#compatibility-checks)    |
| `/ui/x/autra/pix-banking`                                              | [charges](pix-banking/charges.md#control-ui-and-scenarios), [reversals](pix-banking/reversals.md#control-and-ui), [setup](pix-banking/account-setup.md#one-time-setup) |
| `/ui/x/autra/pix-checkout`                                             | [Pix Checkout](acquiring/pix-checkout.md)                             |
| **Look a payment up** screen, **Read back** tab                        | [Read Screens](acquiring/payment-reads.md#read-screens)               |
| `/ui/smoke`                                                            | [Compatibility Checks](pix-banking/README.md#compatibility-checks)    |

## Account Settings

Settings that choose between vendor contradictions or supply what the vendor leaves open:

| Setting                                  | Values (default first)                                                   | Chooses between                                                             | Where                                                                 |
|------------------------------------------|--------------------------------------------------------------------------|-----------------------------------------------------------------------------|-----------------------------------------------------------------------|
| `autra.sale-decline-status`              | `TWO_HUNDRED_WITH_ERRORS`, `UNPROCESSABLE_WITH_ERRORS`                   | the declined `200` of the schema, the `422` of the prose                    | [Where the Outcome Lives](acquiring/card-payments.md#where-the-outcome-lives) |
| `autra.oauth-failure`                    | `BAD_REQUEST_WITH_ERROR_STRING` (`400`), `UNAUTHORIZED_INVALID_CLIENT` (`401`) | reference, guide                                                      | [OAuth](authentication.md#oauth)                                      |
| `autra.oauth-field-casing`               | `CAMEL_CASE`, `SNAKE_CASE`                                               | reference, guide                                                            | [OAuth](authentication.md#oauth)                                      |
| `autra.pre-authorization-request-shape`  | `PUBLISHED_SCHEMA`, `PUBLISHED_GUIDE_EXAMPLE`                            | six required fields, the guide's three                                      | [Pre-Authorization](acquiring/card-payments.md#pre-authorization)     |
| `autra.void-request-shape`               | `PUBLISHED_SCHEMA`, `PUBLISHED_GUIDE_EXAMPLE`                            | the schema's body, the guide's bodyless call                                | [Void](acquiring/card-payments.md#void-and-cancellation)              |
| `autra.merchant-not-found-status`        | `NOT_FOUND` (`404`), `FORBIDDEN` (`403`), `UNPROCESSABLE` (`422`)        | the three statuses `MERCHANT_NOT_FOUND` is published at                     | [Transport](authentication.md#transport)                              |
| `autra.authorizer-rejected-message`      | `05 - Do not honor`; any `NN - text`                                     | the `msg` beside `AUTHORIZER_REJECTED`                                      | [Issuer Detail](acquiring/errors.md#issuer-detail-and-scenario-decline-codes) |
| `autra.acquirer-transaction-identifier`  | `REPORTED`, `NOT_REPORTED`                                               | an acquirer that names the transaction, one that names none                 | [Transaction Identifier](acquiring/identifiers.md#the-acquirers-transaction-identifier) |
| `webhookSecret`                          | none; 32+ characters                                                     | the tenant HMAC secret                                                      | [Headers and Signature](acquiring/webhooks.md#headers-and-signature)  |

## Sources

All fetched on 2026-09-11; the four acquiring response schemas read field by field on 2026-10-06. Section names are
Autra's, Portuguese where Autra writes them.

| Page                                   | URL (under `https://autra.readme.io/reference/`) | Sections used                                                                                                                                  |
|----------------------------------------|---------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------|
| Acesso à API                           | `setup`                                           | "Parte 2 — Gerar token de acesso (a cada hora)", "Parte 3 — Usar o token em chamadas", "Resumo dos mecanismos de segurança", "Erros comuns"     |
| Introdução                             | `introdução`                                      | "Ambientes"                                                                                                                                    |
| Segurança                              | `segurança`                                       |                                                                                                                                                |
| Configuração                           | `configuração-1`                                  |                                                                                                                                                |
| Autra Acquiring                        | `acquiring`                                       | "Conceitos fundamentais", "Resumo dos endpoints", "Status do pagamento", "Idempotência — `orderId`", "Erros comuns", "Boas práticas", "FAQ"      |
| Generate access token                  | `post_v1-oauth-token`                             |                                                                                                                                                |
| Initialize acquiring session           | `post_v1-acquiring-payments-initialize`           |                                                                                                                                                |
| Create credit/debit card payment       | `post_v1-acquiring-payments`                      |                                                                                                                                                |
| Create pre-authorization               | `post_v1-acquiring-payments-pre-authorization`    |                                                                                                                                                |
| Capture pre-authorization              | `post_v1-acquiring-payments-paymentid-capture`    |                                                                                                                                                |
| Void payment (total ou parcial)        | `post_v1-acquiring-payments-paymentid-void`       |                                                                                                                                                |
| Get payment (status e histórico)       | `get_v1-acquiring-payments-paymentid`             |                                                                                                                                                |
| List payments (por estabelecimento)    | `get_v1-acquiring-payments`                       |                                                                                                                                                |
| Create hosted card session             | `createhostedcardsession`                         |                                                                                                                                                |
| Tokenize card                          | `post_v1-acquiring-tokenize-card`                 |                                                                                                                                                |
| React Native Card SDK                  | `react-native-card-sdk`                           | "How it works", "Quick start", "Props reference", "Callback data", "Security & PCI"                                                             |
| Initialize Pix session                 | `post_v1-acquiring-pix-initialize`                |                                                                                                                                                |
| Create Pix Checkout                    | `post_v1-acquiring-pix-checkout`                  |                                                                                                                                                |
| Pix Checkout                           | `pix-checkout`                                    | "Conceitos fundamentais", "State machine", "Idempotência — `orderId`", "Erros comuns", "Limitações conhecidas"                                  |
| Outbound Webhooks                      | `outbound-webhooks`                               | "Domínios suportados", "Formato do payload (envelope Autra)", "Headers enviados", "Validação do `X-Autra-Signature` (HMAC-SHA256)", "Política de entrega + retry", "Como cadastrar a subscription" |
| Checkout Embed SDK                     | `checkout`                                        | "Callback data"                                                                                                                                |

The reference pages come from one OpenAPI document, `Autra Platform API` `1.5.0`, at
https://dash.readme.com/api/v1/api-registry/1tzdu6xmtm6h0qr ("published schema"). The prose pages are the "published
guide". Autra indexes itself at `llms.txt` and serves each page as markdown with `.md` appended; the pages are not
publicly indexed by search engines. Pix Banking also rests on the Pix Banking guide supplied by Autra and on Autra's
written answers, quoted as "Autra answered" in [pix-banking/](pix-banking/README.md).

Published but out of scope: cards, payment links, boleto, Pix Automático, split, 3-D Secure, terminals, fee simulation,
merchant listing. `paymentSplit` is an optional field of the sale this simulator does serve.

### Sandbox

Six published places say a sandbox exists: "Introdução" tables "| Sandbox | Testes e homologação |" with "Base de dados
própria", "Credenciais independentes", "Webhooks separados" and no base-URL column; "Segurança": "Manter ambientes de
sandbox e production com allowlists distintas"; "Configuração": "Sandbox e Production possuem chaves e credenciais
totalmente independentes"; `POST /v1/biometrics/sessions` requires `environment` `"production" | "sandbox"`.

- No sandbox host is published: the OpenAPI declares only `https://api.autra.io` ("Production"); other hosts named are
  `cards.autra.io`, `biometria.autra.io`, `app-api.autra.io`.
- The React Native Card SDK's "There is no separate sandbox — validation runs against production (`api.autra.io` /
  `cards.autra.io`)" is true of that SDK.
- Acquiring publishes no `environment` field; the configurable base URL is this project's.
- The three Postman links (Sandbox, Production, Collection) all answer `404 DEPLOYMENT_NOT_FOUND` from
  `autra-site-beta.vercel.app`, a dead preview deployment; nothing follows from them.
