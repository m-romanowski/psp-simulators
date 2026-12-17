# Pix Banking Webhook Subscription

`PUT /v1/banking/webhooks/{domain}` needs a configured Banking identity. Only `pix-payments` is supported. Sources: the
[PUT reference](https://autra.readme.io/reference/put_v1-banking-webhooks-domain) and
[Outbound Webhooks](https://autra.readme.io/reference/outbound-webhooks), checked on 2026-12-03. Signature:
[Headers and Signature](../acquiring/webhooks.md#headers-and-signature). Codes: [errors.md](errors.md).

| Request field | Behavior                                                                            |
|---------------|-------------------------------------------------------------------------------------|
| `url`         | required HTTP or HTTPS URL with a host and no user information                      |
| `secret`      | optional, at least 32 characters, replaces the shared tenant secret                 |
| `eventTypes`  | optional string array, default `["*"]`, empty lists and duplicates accepted         |
| `enabled`     | optional boolean, default `true`                                                    |
| `auth`        | omitted or `{"type":"NONE"}`                                                        |

Autra requires HTTPS. The simulator also accepts HTTP for any host, so a receiver on a tester's machine is reachable.

The `200` carries `id`, `tenantId`, `domain`, `url`, `secret`, `eventTypes`, `enabled`, `auth`, `createdAt`,
`updatedAt` and `_secretShownOnce: true`. A repeated PUT replaces the subscription, keeping `id` and `createdAt`. One
subscription per account and run. Not implemented: auth other than `NONE`, listing, deletion.

## Event Filters

| Filter                                                                          | Accepted in `eventTypes`                       | Sent by the simulator                | Source                                    |
|---------------------------------------------------------------------------------|------------------------------------------------|--------------------------------------|-------------------------------------------|
| `*`                                                                             | yes                                            | every event it sends                 | PUT schema                                |
| `pix_payment.completed`, `pix_payment.failed`, `pix_payment.rejected`, `pix_payment.error` | yes                                 | —                                    | PUT schema                                |
| `pix_payment.received`                                                          | yes                                            | on a received payment                | the inbound flow supplied for this simulator |
| `pix_reversal.completed`                                                        | only with `reversal-event-filter` incubated    | on a completed reversal              | Autra answered                            |
| `pix_reversal.received`                                                         | only with `reversal-event-filter` incubated    | never (no return credited to the account is modelled) | Autra answered            |

- Autra answered that `pix_reversal.completed` ("your outgoing reversal settled") and `pix_reversal.received` ("a return
  credited to the account") are the only reversal events, and that the explicit `pix_reversal.completed` filter works
  from its next deployment, `["*"]` until then. What production does with the filter today is unstated.
- Without the feature a reversal type is refused `400 INVALID_EVENT_TYPE`, `msg` `<type> cannot be subscribed to by name
  yet. Subscribe with * to receive it.`, naming the first such type, and a reversal event reaches only a subscription
  holding `*` (simulator decision). The setup panel's `pix-webhook` step refuses it the same way.

## Signing Secret

- Leaving `secret` out reuses the active tenant secret, else the configured `webhookSecret`, else generates 64 hex
  characters.
- The tenant secret also signs acquiring webhooks ([Acquiring Webhooks](../acquiring/webhooks.md#simulator)). Each
  attempt signs its unchanged raw body with the current secret. Earlier attempts' headers stay in history. Request and
  response secrets are redacted in audit.
- Reset and identity changes: [Reset and Identity Changes](README.md#reset-and-identity-changes).

## Recorded Deliveries

The recorded body of a delivery, read by the event audit, the webhook history and `GET /__simulator/autra/webhooks`,
withholds the payer: `counterpartyName` and `operationData.payer` of `pix_payment.received`, `counterpartyName` and
`operationData.creditor` of `pix_reversal.completed`, each written `[redacted]`. The receiver gets every field.

Event rules: [`pix_payment.received`](charges.md#received-payments), [`pix_reversal.completed`](reversals.md#webhook).
