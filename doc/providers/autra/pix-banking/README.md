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

- The bearer of [Authentication and Transport](../authentication.md#transport) and standard
  [test-run resolution](../../../core/test-runs.md#test-run-resolution).
- Timestamps use the run clock at microsecond precision.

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
balance. Removing an account releases its identity. EVP keys and the `pix-payments` subscription do not appear in
Payments.
