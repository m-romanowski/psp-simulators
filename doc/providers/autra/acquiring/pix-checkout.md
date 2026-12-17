# Pix Checkout

Acquiring Pix: initialize, then checkout, then the payer step and `settle`. Vendor paths remain `/v1/acquiring/pix/*`.
Webhooks: [Acquiring Webhooks](webhooks.md). `orderId`: [Acquiring Idempotency](idempotency.md).

The **Pix Checkout** tab at `/ui/x/autra/pix-checkout` starts and lists payments of the kind `a Pix Checkout payment`
(the control API's and Payments screen's name); a QR payload on another kind does not put it there. API-created and
operator-created payments share the screen, payer step and `settle` follow-up.

## Initialize Pix Session

`POST /v1/acquiring/pix/initialize`. `documentId` is the merchant's: "CPF ou CNPJ do estabelecimento (merchant)
cadastrado no tenant, somente números. Não é o documento do pagador."

```json
{
  "documentId": "12345678000190"
}
```

```json
{
  "code": "ACCEPTED",
  "transactionalToken": "eyJhbGciOi..."
}
```

`code` has one published value. Failures: `400` `documentId`, `403` token or IP, `404` "Estabelecimento não encontrado
para este tenant (`MERCHANT_NOT_FOUND`)".

Simulator: `code` is always `ACCEPTED`; the card initialize answers `transactionalToken` alone, as published; a token
from either initialize opens either payment call (nothing published forbids it).

## Create Pix Checkout

`POST /v1/acquiring/pix/checkout`. Required `transactionalToken`, `documentId`, `amount`, `currency`; optional
`description` ("Aparece no app do banco do pagador") and `orderId`.

```json
{
  "transactionalToken": "eyJhbGciOi...",
  "documentId": "12345678000190",
  "amount": 99.90,
  "currency": "BRL",
  "description": "Pedido #1234",
  "orderId": "pedido-abc-123"
}
```

Response ("Passo 2: Criar o Pix (gera QR Code)"):

```json
{
  "pixId": "cdb445694be7486e830f720658f9a1a1",
  "status": "PENDING",
  "qrCode": "00020126580014BR.GOV.BCB.PIX0136...",
  "amount": 99.90,
  "currency": "BRL",
  "expiresAt": "2026-05-01T18:30:00Z"
}
```

State machine ("State machine"): `PENDING` → `AUTHORIZED` → `SETTLED`, or `PENDING` → `EXPIRED`; "**Estados terminais:**
`SETTLED`, `EXPIRED`." `PENDING` "QR criado, aguardando pagamento", `AUTHORIZED` "Pagamento confirmado pelo banco (já
caiu no fluxo)", `SETTLED` "Liquidado — dinheiro disponível na conta", `EXPIRED` "QR não foi pago no prazo".

- `qrCode`: "Payload **copia-e-cola** do QR Code". The published example is cut off after `...0136`; Autra publishes no
  complete payload.
- `pixId` equals `operationData.pixId` in webhooks and the Pix `txid`.
- `expiresAt`: "Padrão atual: alguns minutos."
- "**Sem endpoint público de status** — você depende de webhooks para confirmar pagamento."
- "**Sem cancelamento** — Pix Checkout não tem rota de void. Para 'cancelar', basta deixar expirar (`expiresAt`)".
- No split, no instalments.
- "`403` (no `/checkout`) — `transactionalToken` expirou entre os passos 1 e 2 — Refazer o `/initialize`."

## Simulator

- a sessionless `transactionalToken` is `403` with code `UNAUTHORIZED` (the code is an inference; the status is the
  vendor's, and differs from pre-authorization's `400`),
- `amount` must be above zero, `400 INVALID_AMOUNT` (narrowing),
- `expiresAt` is checkout plus **5 minutes**, not configurable,
- `qrCode` is `00020126580014BR.GOV.BCB.PIX01` followed by the `pixId` (`CreatePixCheckout.theQrCodeOf`); **not a
  valid EMV BR Code**; redacted in audit and keyed history,
- NUL in `orderId`, `currency` or `description`: [Amounts and Field Formats](identifiers.md#amounts-and-field-formats),
- normalized:

  | Native                   | Normalized   |
  |--------------------------|--------------|
  | `PENDING`                | `PROCESSING` |
  | `AUTHORIZED`, `SETTLED`  | `SUCCEEDED`  |
  | `EXPIRED`                | `CANCELLED`  |

- payer step `POST /__simulator/autra/hosted/{pixId}/complete`: `PAID` → `AUTHORIZED` ("**Trate `AUTHORIZED` como pago**
  na maioria dos casos"), `ABANDONED` → `EXPIRED`, `DECLINED` refused (no declined state is published), past
  `expiresAt` refused and left `EXPIRED`,
- settlement is the `settle` follow-up (`POST /__simulator/autra/objects/{pixId}/follow-ups/settle`, or "settle
  (payout)" on the payment screen): `AUTHORIZED` → `SETTLED` and `acquiring.payout` queued in one transaction; `422`
  from any other state; normalized stays `SUCCEEDED`. Tester-triggered, because Autra publishes no trigger or timing.
