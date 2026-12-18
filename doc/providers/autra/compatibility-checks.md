# Compatibility Checks

`/ui/smoke` runs these checks in run `smoke` ([core rules](../../core/compatibility-checks.md)). Classes:
`AutraCompatibilityChecks`, `AutraPixBankingChecks`.

## Acquiring

| Check                                              | Compares with                                                                  |
|----------------------------------------------------|--------------------------------------------------------------------------------|
| `POST /v1/oauth/token`                             | `tokenType` and `expiresIn` of the published token example                     |
| `POST /v1/oauth/token with a wrong clientSecret`   | the published refusal's status and `error`                                     |
| `POST /v1/acquiring/payments`                      | `status`, `currency` and the identifier's spelling of the published sale example |
| `POST /v1/acquiring/payments declined`             | the published decline's status, `errors[0].code` and `msg`                      |
| `POST acquiring webhook`                           | the `X-Autra-Signature` prefix and `User-Agent` of a Pix Checkout delivery      |
| `GET /__simulator/autra/audit`                     | `direction` and `outcome` of the simulator's audit-record sample               |

Not covered: every acquiring check's setup creates a payment-method fixture, and the declined sale a scenario rule, but
no check compares a fixture or scenario answer with a sample. No check retries a request or repeats an idempotency key.

## Pix Banking

The checks walk the Pix Banking guide supplied by Autra through the provider API.

| Check                                                            | What it does                                                                                                                                                                                                                                                                      | Guide step |
|------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------|
| `POST /v1/banking/accounts/{accountId}/pix-keys`                 | lists the keys, creates an EVP key, expects the `type` and `status` of the [Banking reference](https://autra.readme.io/reference/banking)'s create example, and finds the key by `value` with that status                                                                         | 1          |
| `POST /v1/banking/pix/charges/immediate paid through its qrCode` | subscribes `pix-payments` without a secret, creates the guide's charge, opens its `qrCode` here, presses Pay, reads the charge back `COMPLETED` and reads the `pix_payment.received` delivery                                                                                      | 2 to 4     |
| `POST /v1/banking/pix/reversals`                                 | refunds part of that payment by the delivered `endToEnd` and the `amount` of Autra's `pix_reversal.completed` example, reads it back `COMPLETED`, finds its delivery by `accountUuid` (as Autra advises) and by the reversal, which this simulator's record of the delivery names, expecting the example's `eventType` and `status`. An example amount the 20.00 payment cannot cover refuses startup | 5          |
| `POST /v1/banking/pix/reversals 91 days after the payment`       | pins the run clock, pays, advances 91 days, expects `409 REFUND_WINDOW_EXPIRED`                                                                                                                                                                                                   |            |

Limits:

- No receiver runs, so deliveries are read from `GET /__simulator/autra/webhooks`. A check sees that an attempt left
  signed `sha256=`, not that a receiver got it, and cannot recompute the HMAC: the record keeps a flattened payload, not
  the bytes sent.
- The shared signing secret is checked by the `secret` the subscription answers: the secret held, not the one a delivery
  was signed with.
- The refund is read back once, right after creation. That relies on the default landing at acceptance. Autra settles
  later and advises against a fixed duration, so the check fails rather than waits when the landing is later.
