# Authentication and Transport

Both product lines use this OAuth endpoint and credential.

## Transport

- Base URL `https://api.autra.io` ("Resumo dos endpoints"; the schema's only server, "Production"). Hosted card page
  origin `https://cards.autra.io` ("Quick start"). The hosted card page URL and the Pix Banking `qrCode` are built on
  `simulator.public-base-url`.
- Token: `POST /v1/oauth/token?grant_type=client_credentials`, `grant_type` a required **query** parameter ("Único valor
  aceito é `client_credentials`"), credential "`Authorization: Basic <base64(clientId:clientSecret)>`".
- Every other call: `Authorization: Bearer <JWT>` (schema `bearerFormat: JWT`), `Content-Type: application/json`.
- Bearer: no refresh token; renew near expiry with a new token call ("Quando o token estiver perto de vencer, faça uma
  nova chamada a `/v1/oauth/token`"); simulator: one hour, fixed ([OAuth](#oauth) lifetime).
- Tenant: a bearer names the account whose credential it was issued for (`AutraAccessToken.accountId`), and that account
  is the tenant. A call without a live bearer is `401` first, so every call a route judges has its tenant resolved.
- `transactionalToken`: "gerado por `/initialize` e usado nas chamadas de pagamento. Válido por poucos minutos", one per
  sale ("Gere um novo a cada venda"); no numeric TTL. Simulator: [Payment Initialize](acquiring/card-payments.md#payment-initialize).

| Status | Where published                                                                                                                   | Published meaning                                                    | Simulator                                                                                         |
|--------|-----------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| `401`  | declared on the sale only ("Token de acesso inválido"); prose: "`401`/`403` token ou IP não autorizado"; Pix guide `401` "JWT expirado" | bad or expired bearer; applying it to operations that declare only `403` is an inference | an unknown or expired bearer: acquiring `401` code `UNAUTHORIZED` (`AutraApi.acquiring`); Pix Banking `401` with no code ([errors](pix-banking/errors.md)) |
| `403`  | initialize, pre-authorization, capture, void, get payment, Pix Checkout, tokenize card ("Token inválido ou IP não autorizado"); card sessions ("Tenant não autenticado ou IP fora da allow-list"); sale ("IP não autorizado ou merchant não encontrado"); Pix guide ("IP não autorizado ou token inválido") | IP allow-list; a client cannot attribute it | no IP allow-list, so never for an address; only `autra.merchant-not-found-status=FORBIDDEN` (`AutraMerchantNotFound.FORBIDDEN`) and the Pix Checkout sessionless token (`CreatePixCheckout.FORBIDDEN`) |

`MERCHANT_NOT_FOUND` is published at `403` (sale), `404` (Pix initialize, both read routes) and `422` (acquiring "Erros
comuns"). `autra.merchant-not-found-status` chooses among them, except on the two read routes, which answer `404`.

## OAuth

Autra publishes the endpoint twice:

|                      | Guide, "Parte 2 — Gerar token de acesso (a cada hora)"                     | Reference, "Generate access token"                                                     |
|----------------------|----------------------------------------------------------------------------|----------------------------------------------------------------------------------------|
| Credential transport | JSON body `client_id`, `client_secret`, `grant_type`                        | `Authorization: Basic <base64(clientId:clientSecret)>`, `grant_type` in the query      |
| Success fields       | `access_token`, `token_type`, `expires_in`                                 | `accessToken`, `tokenType`, `expiresIn`, all `required`                                |
| Failure status       | `401 invalid_client` ("Erros comuns": "`client_id`/`client_secret` errados ou trocados") | `400`                                                                   |
| Failure body         | not published                                                              | `{"error": "<mensagem>"}`, `error` required                                            |
| Lifetime             | "Cache o token por até 3600s"                                              | "A validade padrão é de 1 hora"                                                        |

Simulator decision: the reference by default (it is the OpenAPI and enumerates ten messages); `autra.oauth-field-casing`
reaches the guide's casing and `autra.oauth-failure` its status. The transport is always Basic.

Success (published example `OK`):

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

`400`: "Erro na requisição, credenciais inválidas ou tenant inativo."

| Message                                                     | Cause                                        |
|-------------------------------------------------------------|----------------------------------------------|
| `missing Authorization header`                              | no `Authorization` header                    |
| `missing grant_type`                                        | no `grant_type` query                        |
| `unsupported grant_type`                                    | `grant_type` other than `client_credentials` |
| `missing Authorization Basic`                               | `Authorization` without the `Basic ` prefix  |
| `invalid base64 in Authorization header`                    | payload after `Basic ` is not valid base64   |
| `invalid Basic Auth format, expected clientId:clientSecret` | no `:` after decoding                        |
| `invalid clientId or inactive credentials`                  | unknown or inactive client id                |
| `invalid clientSecret`                                      | secret does not match the stored hash        |
| `tenant not found`                                          | the credential's tenant does not exist       |
| `tenant inactive`                                           | the tenant exists but is disabled            |

The token route declares no `5xx` ([5xx](acquiring/errors.md#5xx)).
