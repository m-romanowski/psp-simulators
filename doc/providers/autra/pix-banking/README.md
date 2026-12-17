# Autra Pix Banking

Pix Banking on an already opened Autra Banking account. Onboarding, KYC and device registration are not implemented.

| Question                                                                                   | File                                     |
|--------------------------------------------------------------------------------------------|------------------------------------------|
| Configure the account and Banking identity, `incubating`, EVP keys, the one-time setup     | [account-setup.md](account-setup.md)     |
| Create and pay an immediate charge, the payer webview, the balance, `pix_payment.received` | [charges.md](charges.md)                 |
| Return a received Pix: rules, idempotency, lifecycle, scenarios, `pix_reversal.completed`  | [reversals.md](reversals.md)             |
| Subscribe `pix-payments`, event filters, the signing secret, recorded deliveries           | [webhooks.md](webhooks.md)               |
| What a status or code means                                                                | [errors.md](errors.md)                   |

## Routes

| Method   | Path                                        | File                                                   |
|----------|---------------------------------------------|--------------------------------------------------------|
| GET/POST | `/v1/banking/accounts/{accountId}/pix-keys` | [EVP Keys](account-setup.md#evp-keys)                  |
| POST     | `/v1/banking/pix/charges/immediate`         | [Immediate Charges](charges.md#immediate-charges)      |
| GET      | `/v1/banking/pix/charges/{id}`              | [Immediate Charges](charges.md#immediate-charges)      |
| GET/POST | `/autra/pix-banking/pay`                    | [Payer Webview](charges.md#payer-webview)              |
| POST     | `/v1/banking/pix/reversals`                 | [Pix Banking Reversals](reversals.md)                  |
| GET      | `/v1/banking/pix/reversals/{id}`, `/v1/banking/pix/reversals` | [Reads](reversals.md#reads)          |
| PUT      | `/v1/banking/webhooks/{domain}`             | [Pix Banking Webhook Subscription](webhooks.md)        |
| any      | any other `/v1/banking` address             | [errors.md](errors.md) (`404`, `405`, `500` fallback, simulator decisions) |

Shared by every `/v1/banking` route:

- An OAuth bearer from the acquiring token route ([Authentication and Transport](../authentication.md)) and standard
  [test-run resolution](../../../core/test-runs.md#test-run-resolution).
- Timestamps use the run clock at microsecond precision.
- EVP keys do not appear in Payments.

## Reset and Identity Changes

Configuration survives a reset. Reapplying the same Banking identity keeps every object below. Reset `ALL` applies to
every run.

| Object                                       | Reset of the run clears it | While it exists                                                                  |
|----------------------------------------------|----------------------------|----------------------------------------------------------------------------------|
| EVP keys                                     | yes                        | changing or removing the Banking identity, or removing the account, is refused   |
| charges and their history                    | yes                        | as above                                                                         |
| receipts, `pix_payment.received` events, balances | yes                   | —                                                                                |
| reversals and their events                   | yes, with their charges    | refused through the charge they belong to                                        |
| the subscription and the active secret       | yes                        | changing `webhookSecret` or the Banking identity, or removing the account, needs a reset first |

After a reset the configured `webhookSecret` is the active secret again. Configuration creates no keys, subscriptions or
balance. Removing an account releases its identity.

## Compatibility Checks

`/ui/smoke` walks the Pix Banking guide supplied by Autra through the provider API in run `smoke`.

| Check                                                            | What it does                                                                                                                                                                                                                                                                      | Guide step |
|------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------|
| `POST /v1/banking/accounts/{accountId}/pix-keys`                 | lists the keys, creates an EVP key, expects the `type` and `status` of the [Banking reference](https://autra.readme.io/reference/banking)'s create example, and finds the key by `value` with that status                                                                         | 1          |
| `POST /v1/banking/pix/charges/immediate paid through its qrCode` | subscribes `pix-payments` without a secret, creates the guide's charge, opens its `qrCode` here, presses Pay, reads the charge back `COMPLETED` and reads the `pix_payment.received` delivery                                                                                      | 2 to 4     |
| `POST /v1/banking/pix/reversals`                                 | refunds part of that payment by the delivered `endToEnd` and the `amount` of Autra's `pix_reversal.completed` example, reads it back `COMPLETED`, finds its delivery by `accountUuid` (as Autra advises) and by the reversal, expecting the example's `eventType` and `status`. An example amount the 20.00 payment cannot cover refuses startup | 5          |
| `POST /v1/banking/pix/reversals 91 days after the payment`       | pins the run clock, pays, advances 91 days, expects `409 REFUND_WINDOW_EXPIRED`                                                                                                                                                                                                   |            |

Limits:

- No receiver runs, so deliveries are read from `GET /__simulator/autra/webhooks`. A check sees that an attempt left
  signed `sha256=`, not that a receiver got it, and cannot recompute the HMAC: the record keeps a flattened payload, not
  the bytes sent.
- The shared signing secret is checked by the `secret` the subscription answers: the secret held, not the one a delivery
  was signed with.
- The refund is read back once, right after creation. That relies on the default landing at acceptance; Autra settles
  later and advises against a fixed duration, so the check fails rather than waits when the landing is later.
