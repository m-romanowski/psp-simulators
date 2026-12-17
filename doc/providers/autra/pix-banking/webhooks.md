# Pix Banking Webhook Subscription

`PUT /v1/banking/webhooks/{domain}` requires an OAuth bearer and a configured Banking identity. This simulator supports
`pix-payments`. The [PUT reference](https://autra.readme.io/reference/put_v1-banking-webhooks-domain) and
[Outbound Webhooks](https://autra.readme.io/reference/outbound-webhooks) were checked on 2026-12-03. The published `X-Autra-Signature`
rule: [Headers and Signature](../acquiring/webhooks.md#headers-and-signature).

| Request field | Behavior                                                                            |
|---------------|-------------------------------------------------------------------------------------|
| `url`         | required HTTP or HTTPS URL with a host and no user information                      |
| `secret`      | optional, at least 32 characters. Replaces the shared tenant secret                 |
| `eventTypes`  | optional string array, defaults to `["*"]`. Empty lists and duplicates are accepted |
| `enabled`     | optional boolean, defaults to `true`                                                |
| `auth`        | omitted or `{"type":"NONE"}`                                                        |

Autra requires HTTPS. The simulator also accepts HTTP for any host, so a receiver on a tester's machine can be reached.

The `200` response contains `id`, `tenantId`, `domain`, `url`, `secret`, `eventTypes`, `enabled`, `auth`, `createdAt`,
`updatedAt` and `_secretShownOnce: true`. Repeated PUT replaces the subscription, retaining `id` and `createdAt`.
Timestamps use the run clock at microsecond precision. There is one persisted subscription per configured account and
run. It does not appear in Payments.

## Event Filters

Supported filters are `*`, `pix_payment.completed`, `pix_payment.failed`, `pix_payment.rejected`, `pix_payment.error`,
`pix_payment.received`, `pix_reversal.completed` and `pix_reversal.received`. `pix_payment.received` follows the
inbound flow supplied for this simulator, and the reversal events follow Autra's answer, while the PUT schema lists only
outbound payment events. Incoming Banking payment and reversal delivery use this subscription.

- Autra answered: "The only reversal events are pix_reversal.completed (your outgoing reversal settled) and
  pix_reversal.received (a return credited to the account)." This simulator never sends `pix_reversal.received`,
  because it does not model a return credited to the account. A subscription may still name it.
- Autra answered that `eventTypes: ["pix_reversal.completed"]` can be subscribed from its next deployment, and that
  until then a client subscribes with `["*"]`. Unless the account incubates `reversal-event-filter`
  ([Incubating Features](account-setup.md#incubating-features)), an `eventTypes` naming `pix_reversal.completed` or
  `pix_reversal.received` is refused `400 INVALID_EVENT_TYPE` with `msg` `<type> cannot be subscribed to by name yet.
  Subscribe with * to receive it.`, naming the first such type, and a reversal event reaches only a subscription
  holding `*`. Simulator decision. Autra did not say what production does with the explicit filter today. The setup
  panel's `pix-webhook` step refuses it the same way.

## Signing Secret

- Omitting `secret` reuses the active tenant secret, then the configured `webhookSecret`, or generates 64 hex characters
  if neither exists.
- The active secret is shared with Checkout. Each delivery attempt signs its unchanged raw body using the current
  secret. Previous attempt headers remain in history. Request and response secrets are redacted in audit.
- Reapplying configuration preserves the subscription and active secret. Changing the configured `webhookSecret`,
  Banking identity, or removing the account requires a reset while subscription state exists.
- Reset clears subscriptions, EVP keys and active secrets, retaining configuration. Reset `ALL` applies to every run.
  The configured `webhookSecret` becomes effective again after reset.

## Errors

- Simulator error choices are `400 INVALID_URL`, `SECRET_TOO_SHORT`, `INVALID_EVENT_TYPE`, `UNSUPPORTED_DOMAIN`,
  `UNSUPPORTED_AUTH` and `BAD_REQUEST`.
- Extra fields and wrong JSON types are refused. A NUL character in `secret` returns `400 BAD_REQUEST`. PostgreSQL text
  cannot hold NUL.
- An account without Banking identity returns `404 ACCOUNT_NOT_FOUND`. Bearer failures use the same `401` response as
  the [EVP routes](account-setup.md#evp-keys).
- Subscription auth other than NONE, listing and deletion are not implemented.

## Recorded Deliveries

The recorded body of a delivery, read by the event audit, the webhook history and `/__simulator/autra/webhooks`,
withholds the payer. For `pix_payment.received` that is `counterpartyName` and `operationData.payer`, for
`pix_reversal.completed` `counterpartyName` and `operationData.creditor`, each field written `[redacted]`. The receiver
is sent every field.

Event rules: [`pix_payment.received`](charges.md#received-payments),
[`pix_reversal.completed`](reversals.md#webhook).
