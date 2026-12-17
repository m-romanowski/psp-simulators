# Autra Simulator Contract

The vendor contract for Autra and what this simulator answers. One provider id, `autra`, serves two product lines ([one
OAuth credential](authentication.md)). The acquirer behind Autra is Dock ("Você não fala com o adquirente — só com a API
da Autra."); several irregular acquiring shapes are Dock's, passed through.

Each statement names its evidence class ([Evidence Classes](../../core/README.md#evidence-classes)). A tenant of either
Autra environment is released only "exclusivamente por meio do canal oficial", "após validação do contexto da parceria", with an allow-listed IP; there is no
self-serve signup, so live-probe evidence is rare and labelled where used.

| Question                                                                                                  | Where                                     |
|-----------------------------------------------------------------------------------------------------------|-------------------------------------------|
| Base URL, OAuth token, bearer, what a `401` or `403` means                                                | [authentication.md](authentication.md)    |
| Card sessions, sale, pre-authorization, capture, void, payment status, reads, Pix Checkout, acquiring webhooks and errors | [acquiring/](acquiring/README.md) (routes table there) |
| Pix Banking account, EVP keys, charges, received payments, reversals, subscription, errors                | [pix-banking/](pix-banking/README.md) (routes table there) |

## Simulator Routes and Screens

| Route or screen                                                        | File                                                                  |
|------------------------------------------------------------------------|-----------------------------------------------------------------------|
| `PUT /__simulator/autra/config`                                        | [Account Settings](#account-settings), [Account Configuration](pix-banking/account-setup.md#account-configuration) |
| `GET`/`POST /__simulator/autra/accounts/{accountId}/setup[/{step}]`    | [One-Time Setup](pix-banking/account-setup.md#one-time-setup)         |
| `GET /__simulator/autra/accounts/{accountId}/balance`                  | [Received Payments](pix-banking/charges.md#received-payments)         |
| `POST /__simulator/autra/originations`                                 | [charges](pix-banking/charges.md#control-ui-and-scenarios), [reversals](pix-banking/reversals.md#control-and-ui) |
| `POST /__simulator/autra/scenarios`                                    | [reversal scenarios](pix-banking/reversals.md#scenarios), [charge scenarios](pix-banking/charges.md#control-ui-and-scenarios), [acquiring decline codes](acquiring/errors.md#issuer-detail-and-scenario-decline-codes), [void presets](acquiring/card-payments.md#void-and-cancellation) |
| `/__simulator/autra/fixtures/payment-methods`, `/__simulator/autra/personas` | [Test Data](acquiring/test-data.md)                                   |
| explicit scheduling of a stored event                                  | [`pix_payment.received`](pix-banking/charges.md#received-payments), [`pix_reversal.completed`](pix-banking/reversals.md#webhook) |
| `POST /__simulator/autra/hosted/{id}/complete`                         | [card session](acquiring/card-sessions.md#payer-step), [Pix Checkout](acquiring/pix-checkout.md#simulator) |
| `POST /__simulator/autra/objects/{pixId}/follow-ups/settle`            | [Pix Checkout](acquiring/pix-checkout.md#simulator)                   |
| `GET /__simulator/autra/webhooks`                                      | [Recorded Deliveries](pix-banking/webhooks.md#recorded-deliveries), [Compatibility Checks](compatibility-checks.md) |
| `/ui/x/autra/pix-banking`                                              | [charges](pix-banking/charges.md#control-ui-and-scenarios), [reversals](pix-banking/reversals.md#control-and-ui), [setup](pix-banking/account-setup.md#one-time-setup) |
| `/ui/x/autra/pix-checkout`                                             | [Pix Checkout](acquiring/pix-checkout.md)                             |
| **Look a payment up** screen, **Read back** tab                        | [Read Screens](acquiring/payment-reads.md#read-screens)               |
| `/ui/smoke`                                                            | [Compatibility Checks](compatibility-checks.md)                       |

## Account Settings

Keys of an account's `configuration` in `PUT /__simulator/autra/config`. Defaults come first. `clientSecret` and
`webhookSecret` are secret fields: no read, screen or bundle carries them (`AutraMerchant.ACCOUNT_FIELDS`). The run
setting `webhook.retryPlan` is declared (`AutraSettings.DECLARED`) and applies to every Autra delivery; its default is
the published plan, `PT0S`, ten of `PT1M`, five of `PT10M` ([Delivery](acquiring/webhooks.md#delivery)).

| Setting                                  | Values and bounds                                                                 | Meaning or choice                                                           | Where                                                                 |
|------------------------------------------|-----------------------------------------------------------------------------------|-----------------------------------------------------------------------------|-----------------------------------------------------------------------|
| `clientId`, `clientSecret`               | required; `clientId` unique in the run                                            | the HTTP Basic credential of `POST /v1/oauth/token`                          | [OAuth](authentication.md#oauth)                                      |
| `documentId`                             | required; digits only, 1 to 32; unique in the run                                 | the merchant's CPF or CNPJ, the acquiring establishment                     | [Account Configuration](pix-banking/account-setup.md#account-configuration) |
| `bankingAccountUuid`, `tenantId`         | both or neither; canonical lowercase UUIDs; each unique in the run                | the already opened Banking account and its tenant                           | [Account Configuration](pix-banking/account-setup.md#account-configuration) |
| `ownerId`                                | required with the Banking identity and refused without it; free text, stripped    | the Banking account owner                                                   | [Account Configuration](pix-banking/account-setup.md#account-configuration) |
| `incubating`                             | none; comma-separated `reversal-correlation`, `reversal-event-filter`; needs the Banking identity | announced Autra features the account already behaves by        | [Incubating Features](pix-banking/account-setup.md#incubating-features) |
| `webhookSecret`                          | none; 32+ characters                                                              | the initial tenant HMAC secret; a subscription PUT can replace it           | [Signing Secret](pix-banking/webhooks.md#signing-secret)              |
| `autra.sale-decline-status`              | `TWO_HUNDRED_WITH_ERRORS`, `UNPROCESSABLE_WITH_ERRORS`                            | the declined `200` of the schema, the `422` of the prose                    | [Where the Outcome Lives](acquiring/card-payments.md#where-the-outcome-lives) |
| `autra.oauth-failure`                    | `BAD_REQUEST_WITH_ERROR_STRING` (`400`), `UNAUTHORIZED_INVALID_CLIENT` (`401`)    | reference, guide                                                            | [OAuth](authentication.md#oauth)                                      |
| `autra.oauth-field-casing`               | `CAMEL_CASE`, `SNAKE_CASE`                                                        | reference, guide                                                            | [OAuth](authentication.md#oauth)                                      |
| `autra.pre-authorization-request-shape`  | `PUBLISHED_SCHEMA`, `PUBLISHED_GUIDE_EXAMPLE`                                     | six required fields, the guide's three                                      | [Pre-Authorization](acquiring/card-payments.md#pre-authorization)     |
| `autra.void-request-shape`               | `PUBLISHED_SCHEMA`, `PUBLISHED_GUIDE_EXAMPLE`                                     | the schema's body, the guide's bodyless call                                | [Void](acquiring/card-payments.md#void-and-cancellation)              |
| `autra.merchant-not-found-status`        | `NOT_FOUND` (`404`), `FORBIDDEN` (`403`), `UNPROCESSABLE` (`422`)                 | the three statuses `MERCHANT_NOT_FOUND` is published at                     | [Transport](authentication.md#transport)                              |
| `autra.authorizer-rejected-message`      | `05 - Do not honor`; any `NN - text` (`[0-9]{2} - .+`)                             | the `msg` beside `AUTHORIZER_REJECTED`                                      | [Issuer Detail](acquiring/errors.md#issuer-detail-and-scenario-decline-codes) |
| `autra.acquirer-transaction-identifier`  | `REPORTED`, `NOT_REPORTED`                                                        | an acquirer that names the transaction, one that names none                 | [Transaction Identifier](acquiring/identifiers.md#the-acquirers-transaction-identifier) |

## Sources

Fetched on 2026-09-11; the four acquiring response schemas read field by field on 2026-10-06. Section names are Autra's,
Portuguese where Autra writes them. Pix Banking also rests on the Pix Banking guide supplied by Autra and on Autra's
written answers ("Autra answered").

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
https://dash.readme.com/api/v1/api-registry/1tzdu6xmtm6h0qr (published schema); the prose pages are published rule.
Autra indexes itself at `llms.txt` and serves each page as markdown with `.md` appended; search engines do not index the
pages.

Out of scope: cards, payment links, boleto, Pix Automático, split, 3-D Secure, terminals, fee simulation, merchant
listing.

### Sandbox

Published pages say a sandbox exists: "Introdução" ("| Sandbox | Testes e homologação |", "Base de dados própria",
"Credenciais independentes", "Webhooks separados", no base-URL column), "Segurança" ("Manter ambientes de sandbox e
production com allowlists distintas"), "Configuração" ("Sandbox e Production possuem chaves e credenciais totalmente
independentes"), and `POST /v1/biometrics/sessions` (`environment` `"production" | "sandbox"`).

- No sandbox host is published. The OpenAPI declares only `https://api.autra.io` ("Production"); other hosts named are
  `cards.autra.io`, `biometria.autra.io`, `app-api.autra.io`.
- The React Native Card SDK's "There is no separate sandbox — validation runs against production" is true of that SDK.
- Acquiring publishes no `environment` field; the configurable base URL is this project's.
- The three Postman links (Sandbox, Production, Collection) answer `404 DEPLOYMENT_NOT_FOUND` from
  `autra-site-beta.vercel.app`, a dead preview deployment.
