# Authentication and Transport

Shared by both product lines: Pix Banking uses the same OAuth endpoint and credentials as acquiring.

## Transport

- Base URL `https://api.autra.io` ("Resumo dos endpoints"; the schema's single "Production" server). Hosted card page
  origin `https://cards.autra.io` ("Quick start"). Served here under `simulator.public-base-url` (see
  [Hosted Card Page](acquiring/card-sessions.md#hosted-card-page)).
- OAuth: `POST /v1/oauth/token?grant_type=client_credentials`; `grant_type` is a required **query** parameter, "Único
  valor aceito é `client_credentials`". Credentials: "`Authorization: Basic <base64(clientId:clientSecret)>`".
- Every other call: `Authorization: Bearer <JWT>`, `Content-Type: application/json`. Schema: `bearer`, `bearerFormat:
  JWT`.
- Bearer validity: "A validade padrão é de 1 hora. Recomenda-se cachear o token e renová-lo apenas próximo da expiração."
  "Não há refresh token — é sempre uma nova chamada de `/oauth/token`." Simulator: one hour, fixed.
- `transactionalToken`: "gerado por `/initialize` e usado nas chamadas de pagamento. Válido por poucos minutos." "Posso
  reaproveitar o `transactionalToken` em várias vendas? Não. Gere um novo a cada venda." No numeric TTL.
- IP allow-list: most acquiring operations declare `403` "Token inválido ou IP não autorizado" (initialize,
  pre-authorization, capture, void, get payment, Pix Checkout, tokenize card); card sessions say "Tenant não autenticado
  ou IP fora da allow-list". A client cannot attribute such a `403`.
- `401` is declared on one operation only: the sale, "Token de acesso inválido", beside `403` "IP não autorizado ou
  merchant não encontrado". Prose elsewhere: "`401`/`403` token ou IP não autorizado"; the Pix guide gives `401` "JWT
  expirado" and `403` "IP não autorizado ou token inválido". Published split: `401` bad or expired bearer, `403` IP.
  Applying it to operations that declare only `403` is an inference.
- `MERCHANT_NOT_FOUND` is published at `403` (sale), `404` (Pix initialize, both read routes) and `422` (acquiring "Erros
  comuns"). `autra.merchant-not-found-status` chooses among the three, except on the two read routes
  ([Payment Lookup](acquiring/payment-reads.md#payment-lookup)).

Simulator: an unknown or expired bearer is `401` with code `UNAUTHORIZED` on every route (`AutraApi.acquiring`). There
is no IP allow-list, so the address half of Autra's `403` is produced by nothing. The two `403`s this simulator answers
are both attributable: `autra.merchant-not-found-status=FORBIDDEN` (`AutraMerchantNotFound.FORBIDDEN`) and the Pix
checkout's sessionless token (`CreatePixCheckout.FORBIDDEN`).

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
reaches the guide's body casing and `autra.oauth-failure` its status. The transport is always Basic.

Success (published example `OK`):

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

`400`: "Erro na requisição, credenciais inválidas ou tenant inativo. O corpo devolve `{"error": "<mensagem>"}`."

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

The token route declares no `5xx`; see [5xx](acquiring/errors.md#5xx).
