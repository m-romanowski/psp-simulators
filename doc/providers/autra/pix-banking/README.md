# Autra Pix Banking

Pix Banking on an already opened Autra Banking account: EVP keys, `pix-payments` webhook subscriptions, immediate
charges, received payments and reversals. Onboarding, KYC and device registration are not implemented. OAuth and
transport are shared with acquiring: [Authentication and Transport](../authentication.md).

| Question                                                                                         | File                                     |
|--------------------------------------------------------------------------------------------------|------------------------------------------|
| Configure an account, the Banking identity, `incubating` features, EVP keys, the one-time setup | [account-setup.md](account-setup.md)     |
| Create and pay an immediate charge, the payer webview, the balance, `pix_payment.received`       | [charges.md](charges.md)                 |
| Return a received Pix: rules, idempotency, settlement, scenarios, `pix_reversal.completed`       | [reversals.md](reversals.md)             |
| Subscribe `pix-payments`, event filters, the signing secret, recorded deliveries                 | [webhooks.md](webhooks.md)               |

| Method | Path                                        | File                                                   |
|--------|---------------------------------------------|--------------------------------------------------------|
| GET    | `/v1/banking/accounts/{accountId}/pix-keys` | [EVP Keys](account-setup.md#evp-keys)                  |
| POST   | `/v1/banking/accounts/{accountId}/pix-keys` | [EVP Keys](account-setup.md#evp-keys)                  |
| POST   | `/v1/banking/pix/charges/immediate`         | [Immediate Charges](charges.md#immediate-charges)      |
| GET    | `/v1/banking/pix/charges/{id}`              | [Immediate Charges](charges.md#immediate-charges)      |
| POST   | `/v1/banking/pix/reversals`                 | [Pix Banking Reversals](reversals.md)                  |
| GET    | `/v1/banking/pix/reversals/{id}`            | [Reads](reversals.md#reads)                            |
| GET    | `/v1/banking/pix/reversals`                 | [Reads](reversals.md#reads)                            |
| PUT    | `/v1/banking/webhooks/{domain}`             | [Pix Banking Webhook Subscription](webhooks.md)        |

## The /v1/banking Namespace

The `/v1/banking` namespace returns `404 NOT_FOUND` for unknown routes, `405 METHOD_NOT_ALLOWED` for unsupported
methods, and `500 INTERNAL_ERROR` for unhandled failures, using `{"errors":[{"code":"...","msg":"..."}]}`. These
fallback responses are simulator decisions. `/v1/banking-other` is outside this namespace.

## Compatibility Checks

`/ui/smoke` walks the Pix Banking guide supplied by Autra through the provider API in run `smoke`.

| Check                                                            | What it does                                                                                                                                                                                                                                                                      | Guide step |
|------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------|
| `POST /v1/banking/accounts/{accountId}/pix-keys`                 | lists the keys, creates an EVP key, expects the `type` and `status` of the [Banking reference](https://autra.readme.io/reference/banking)'s create example and finds the key it created, by `value`, listed with that status                                                       | 1          |
| `POST /v1/banking/pix/charges/immediate paid through its qrCode` | subscribes `pix-payments` without a secret, creates the guide's charge, opens its `qrCode` on this simulator, presses Pay, reads the charge back `COMPLETED` and reads the `pix_payment.received` delivery                                                                         | 2 to 4     |
| `POST /v1/banking/pix/reversals`                                 | refunds part of that payment by the delivered `endToEnd`, the `amount` of Autra's `pix_reversal.completed` example, reads the refund back `COMPLETED` and finds its delivery by `accountUuid`, as Autra advises, and by the reversal its POST created, which this simulator's record of the delivery names, expecting the example's `eventType` and `status`. An example amount the 20.00 payment cannot cover refuses startup | 5          |
| `POST /v1/banking/pix/reversals 91 days after the payment`       | pins the run clock, pays, advances the clock 91 days and expects `409 REFUND_WINDOW_EXPIRED`                                                                                                                                                                                      |            |

Limits of the checks:

- A check runs no receiver, so deliveries are read from this simulator's webhook record, `GET /__simulator/autra/webhooks`.
  It sees that an attempt left signed with a `sha256=` signature, not that a receiver got it. It cannot recompute the
  HMAC, because the record keeps a flattened payload and not the bytes sent.
- For the reuse of the acquiring signing secret it reads the `secret` the subscription answers, which shows the secret
  held, not that a delivery was signed with it.
- The refund check reads the refund back once, right after creating it. It relies on this simulator landing a refund
  `COMPLETED` at acceptance by default, while Autra settles it later and advises against relying on a fixed duration, so
  the check fails rather than waits when the landing moment is later.
