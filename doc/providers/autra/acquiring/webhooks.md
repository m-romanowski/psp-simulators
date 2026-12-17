# Acquiring Webhooks

Published on "Outbound Webhooks" unless marked. Subscriptions are per domain, `PUT /v1/banking/webhooks/{domain}`; the
`acquiring` domain covers "Adquirência (POS + Pix Checkout)". Delivered only "para merchants cadastrados/associados na
plataforma Autra." The `pix-payments` subscription this simulator serves:
[Pix Banking Webhook Subscription](../pix-banking/webhooks.md).

## Headers and Signature

| Header              | Value                                                         |
|---------------------|---------------------------------------------------------------|
| `Content-Type`      | `application/json`                                            |
| `User-Agent`        | `Autra-Webhooks/1.0`                                          |
| `X-Autra-Signature` | `sha256=<hex lowercase>`                                      |
| `Authorization`     | "Opcional, conforme `auth` da subscription (Basic ou Bearer)" |

Transport auth modes: `NONE` (default), `BASIC`, `BEARER`, `HEADER`; a custom header may not be `Host`,
`Content-Length`, `Content-Type`, `X-Autra-Signature` or `User-Agent`.

Signature ("Validação do `X-Autra-Signature` (HMAC-SHA256)"):

- `"sha256=" + hex(HMAC-SHA256(secret, raw_body))`, lowercase: "Não aplique `toUpperCase` na comparação",
- secret: "uma string de 32+ chars **única por tenant** — compartilhada entre todos os domínios. Não há secret separado
  por domínio"; server-generated ones are 64 hex characters,
- over the raw bytes: "Capture os bytes ANTES de qualquer parse",
- "Compare a string inteira (`"sha256=" + hex`) ou strippe de ambos os lados",
- constant-time; a mismatch is answered **401**,
- every retry is re-signed with the tenant's current secret.

## Events and Envelope

Event types on `acquiring` (closed for the domain): `acquiring.financial_transaction`, `acquiring.payout`,
`acquiring.financial_cycle`, `acquiring.payment_slip_notification`, `acquiring.merchant_onboarding_status`. Every
published type is dotted.

Envelope, "sempre presentes": `eventId` (UUID), `eventType`, `occurredAt` (ISO-8601 UTC), `tenantId`, `userDocument`,
`ownerId`, `status`, `counterpartyName`, optional `flavor`, `operationData`. "**Use pra idempotência** (mesmo `eventId`
pode chegar até 16 vezes em retry)." "roteie por `(tenantId, userDocument)`."

Pix transaction ("Passo 4: Receber confirmação", variant A):

```json
{
  "eventId": "a58720d1-0a70-4012-b718-936e521f81b8",
  "eventType": "acquiring.financial_transaction",
  "occurredAt": "2026-07-27T22:18:42Z",
  "status": "AUTHORIZED",
  "operationData": {
    "subject": "FINANCIAL_TRANSACTION",
    "productType": "PIX",
    "orderId": "pedido-abc-123",
    "pixId": "cdb445694be7486e830f720658f9a1a1",
    "payload": {
      "slug": "A13CA0...",
      "muid": "1a0b5369...",
      "transactionStatus": "AUTHORIZED",
      "totalAmount": 10,
      "currency": "BRL"
    }
  }
}
```

Pix settlement (variant B):

```json
{
  "eventId": "41f4ffd2-285b-40c3-aec8-655800e00676",
  "eventType": "acquiring.payout",
  "occurredAt": "2026-07-27T22:18:43Z",
  "operationData": {
    "subject": "PAYOUT",
    "productType": "PIX",
    "orderId": "pedido-abc-123",
    "pixId": "cdb445694be7486e830f720658f9a1a1",
    "payload": {
      "payoutId": "A13CA0...",
      "status": "SETTLED",
      "amount": 10,
      "expectedSettlementDate": "2026-07-27"
    }
  }
}
```

Card (the envelope sample, "Request"):

```json
{
  "eventId": "01963e6f-aa00-7c00-9d00-000000000001",
  "eventType": "acquiring.financial_transaction",
  "occurredAt": "2026-05-20T15:25:00Z",
  "tenantId": "2916bfe7-ecec-46bc-bc51-8a19aa593c1a",
  "userDocument": "25055662000190",
  "ownerId": "019d4f6e-c21d-4199-9424-9c37a2a1c65d",
  "status": "AUTHORIZED",
  "counterpartyName": "Fulano de Tal",
  "operationData": {
    "subject": "FINANCIAL_TRANSACTION",
    "productType": "CREDIT",
    "slugMerchant": "57DA076635814851A7A4B36FEDB340BB",
    "orderId": "pedido-abc-123",
    "payerName": "Fulano de Tal",
    "payerDocument": "12345678901",
    "payerEmail": "fulano@example.com",
    "payload": {
      "rrn": "010008094933",
      "muid": "26F9758DB70336D7547CCA2ECA1C76D4",
      "slug": "4C037E901ADD45E29BA9C80C00A71745",
      "totalAmount": 12.50,
      "productType": "PREPAID_DEBIT",
      "transactionStatus": "AUTHORIZED"
    }
  }
}
```

`operationData` rules:

- correlation fields `orderId`, `pixId`, `payerName`, `payerDocument`, `payerEmail`, `paymentLinkSlug` are all optional:
  "cada um só aparece se houver valor — trate todos como opcionais". No `paymentId`. A card event correlates by
  `orderId`, `slugMerchant` or `payload.rrn`,
- `productType` is open, observed `CREDIT`, `DEBIT`, `PREPAID_CREDIT`, `PREPAID_DEBIT`, `PIX`, `VOUCHER`: "Desserialize
  `productType` como string e tenha um caminho de fallback". No `CARD`,
- `payload` is passed through: "Parseie de forma **tolerante** — campos podem ser adicionados sem aviso." Its status is
  `transactionStatus`,
- "**`totalAmount`** é **decimal em reais** (ex.: `12.50`, `0.01`) — **não** é inteiro em centavos",
- "`acquiring.payout.payload.payoutId` == `acquiring.financial_transaction.payload.slug`"; `muid` differs from `pixId`,
- **the outcome sits in different places**: a transaction has top-level `status` and `payload.transactionStatus`; a
  payout example has **no top-level `status`**, only `payload.status`, although the page lists `status` as always
  present.

Meaning:

- `AUTHORIZED`: "**Trate `AUTHORIZED` como pago** na maioria dos casos (o valor está garantido). Só aguarde `SETTLED` se
  for fluxo crítico."
- `EXPIRED`: unpaid (simulator decision).
- payout `SETTLED`: "**`SETTLED` é quando você pode liberar o produto/serviço.**"
- `acquiring.financial_cycle` resolves a pending reversal by `rrn`, **payload unpublished**.
- "Eventos **intermediários** (PROCESSING, ACCEPTED, FILES_PENDING etc.) **não** disparam webhook."

## Delivery

"Política de entrega + retry":

| Phase            | Behaviour                                                |
|------------------|----------------------------------------------------------|
| attempt 1        | synchronous at the moment of the event, 5-second timeout |
| attempts 2–11    | one per minute                                           |
| attempts 12–16   | one per ten minutes                                      |
| after attempt 16 | abandoned, recorded as `DESPREZADO`                      |

"**Total: 16 tentativas em ~60 min** antes de DESPREZAR." Only `2xx` counts; a timeout re-queues. The published
receiver guidance is to answer immediately and process asynchronously, because of the 5-second timeout.

## Simulator

Pix only; deliveries appear on the **Webhooks** screen.

- renders `acquiring.financial_transaction` and `acquiring.payout` from the Pix examples, each with its own status
  placement; the other three types are refused (no payload published),
- envelope `eventId`, `eventType`, `occurredAt`, `userDocument` (the merchant's `documentId`), `status` (not on a
  payout) and `operationData`; **no** `tenantId`, `ownerId`, `counterpartyName` (none exists in this contract, and the
  Pix examples carry none),
- amounts are JSON numbers,
- the retry plan above is the default of `webhook.retryPlan`,
- nothing is queued for a `PENDING` Pix, or for a merchant with no callback target,
- a Pix past `expiresAt` reads `EXPIRED` by the clock and queues nothing; the `ABANDONED` payer step moves it to
  `EXPIRED` and queues `acquiring.financial_transaction` with `status` and `payload.transactionStatus` `EXPIRED`; SEND
  of that event on an `EXPIRED` Pix is honoured,
- `acquiring.payout` is queued by `settle` ([Simulator](pix-checkout.md#simulator)); `payload.status` is the Pix's
  stored status. SEND of `acquiring.payout` is a resend: `SETTLED` only; `AUTHORIZED` is `422` naming `settle`,
- each attempt is signed with the current tenant secret, including retries of queued events. Without a secret, Checkout
  callbacks are unsigned. The tenant secret is shared with the `pix-payments` subscription
  ([Signing Secret](../pix-banking/webhooks.md#signing-secret)),
- no card webhooks: the one card example carries `slugMerchant`, `payerName`, `payerDocument`, `payerEmail`, which no
  request here supplies.
