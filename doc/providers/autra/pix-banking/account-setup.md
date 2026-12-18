# Pix Banking Account Setup

## Account Configuration

`PUT /__simulator/autra/config` configures an already opened Pix Banking account on an Autra account. Field names,
values and bounds: [Account Settings](../README.md#account-settings).

```json
{
  "testRunId": "banking-e2e",
  "accounts": [
    {
      "accountId": "merchant",
      "configuration": {
        "clientId": "synthetic-client",
        "clientSecret": "synthetic-secret",
        "documentId": "12345678000190",
        "bankingAccountUuid": "550e8400-e29b-41d4-a716-446655440000",
        "tenantId": "016a5e60-651e-471f-9dcb-5a32ad0a53c4",
        "ownerId": "owner-0001"
      }
    }
  ]
}
```

- `ownerId` and `documentId` become the `ownerId` and `userDocument` of every
  [`pix_reversal.completed`](reversals.md#webhook). Autra's example carries both fields. Their sources are simulator
  decisions. Both change at any time, also while the account holds Banking state,
  and apply to events built afterwards. Requiring `ownerId` with the Banking identity, and `documentId` on every account,
  is a simulator decision.
- Every account configures acquiring through `documentId`, and Banking through `bankingAccountUuid`, `tenantId` and
  `ownerId`. Autra has not said a Banking account has an acquiring establishment (simulator decision). A Banking
  account's bearer therefore also opens acquiring sessions, and the account appears in Pix Checkout, acquiring
  originations and the payments read. `autra.merchant-not-found-status` applies to document mismatches.
- A database holding a Banking account without an owner, or an account without a document, cannot apply the current
  schema and must be reset.
- Each Autra account holds one Banking account and is a separate tenant within its run. One configuration request can
  exchange identities between accounts atomically. Conflicting concurrent writes are refused without partial changes.
- Runs may reuse account labels, credentials and Banking identities. Credentials shared by several runs need explicit
  run selection, by `X-Simulator-Test-Run-Id` or a route alias
  ([test-run resolution](../../../core/test-runs.md#test-run-resolution)). Clients sharing a run and account share its
  state.
- Reset clears the run's sessions and execution state ([Reset and Identity Changes](README.md#reset-and-identity-changes)).
- Pairing exposes `AUTRA_BANKING_ACCOUNT_UUID`, `AUTRA_TENANT_ID` and `AUTRA_DOCUMENT_ID` beside the credentials, and the
  account form shows them too.

### Incubating Features

`incubating` lists, comma-separated, features Autra announced and has not confirmed live. A listed feature behaves as
announced. Unlisted, the account behaves as Autra describes its live service. An unknown name is refused, and so is any
feature without `bankingAccountUuid` and `tenantId`. A change applies from the next request. A confirmed feature becomes
the default. The `autra_merchant_incubating` constraint admits exactly these features, stored upper-case with `_`
(`REVERSAL_CORRELATION`, `REVERSAL_EVENT_FILTER`). Adding or retiring one is a migration.

| Feature                 | Effect                                                                                                                       | Evidence                                                                                                                 |
|-------------------------|------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------|
| `reversal-correlation`  | `operationData` of `pix_reversal.completed` also carries `reversalId` and `idempotencyKey` ([Webhook](reversals.md#webhook)) | Autra announced both fields                                                                                              |
| `reversal-event-filter` | a `pix-payments` subscription may name `pix_reversal.completed` and `pix_reversal.received` ([filters](webhooks.md#event-filters)) | Autra announced the `pix_reversal.completed` filter for its next deployment. Admitting `pix_reversal.received` too is a simulator decision |

## EVP Keys

| Method | Path                                        | Response                 |
|--------|---------------------------------------------|--------------------------|
| GET    | `/v1/banking/accounts/{accountId}/pix-keys` | `200`, `{"items":[...]}` |
| POST   | `/v1/banking/accounts/{accountId}/pix-keys` | `200`, the created key   |

`{accountId}` is the configured `bankingAccountUuid`. The [Banking guide](https://autra.readme.io/reference/banking)
specifies the routes and fields.

- POST accepts `{"type":"EVP"}` and creates a new key per call: `type`, `value` (a generated UUID), `status` `ACTIVE`,
  `accountId`, `createdAt`. GET starts empty.
- Keys persist in PostgreSQL and belong to one account in one run.
- Key removal and device authorization are not implemented. Codes: [errors.md](errors.md).

## One-Time Setup

`GET /__simulator/autra/accounts/{accountId}/setup?testRunId=...` reads steps 1 and 2 of the Pix Banking guide for one
account and changes nothing. The Pix Banking screen's setup panel shows the same, one block per account.
`POST /__simulator/autra/accounts/{accountId}/setup/{step}?testRunId=...` performs a step and answers the setup as read
after it. An app, and the payer journeys, do both steps through the provider API instead.

| Step | Lists                                                                                   | `DONE` when                                                                                         |
|------|-----------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|
| 1    | each key's `value`, `type`, `status`, `createdAt`, oldest first                          | the account has a key                                                                               |
| 2    | the subscription's `url`, `eventTypes`, `enabled`, `createdAt`, `updatedAt`, `signing secret` | the subscription is enabled and its `eventTypes` hold `*` or `pix_payment.received`, the condition for delivering a received payment |

- Without a subscription step 2 is `TO_DO` and names the secret a PUT leaving out `secret` would sign with.
- `signing secret` says only whether a secret is active and where it came from: the configured `webhookSecret`, or a
  subscription PUT (sent or generated). The value is never read back.
- Every account the run configures answers. One without a Banking identity answers `200`, "not configured", with no
  step. An account the run does not configure is `404`. The balance route is `404` for an account without a Banking
  identity.

| Step `{step}` | Does                                                                                     | Fields                                                                                           |
|---------------|------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------|
| `pix-key`     | step 1, through `POST /v1/banking/accounts/{accountId}/pix-keys`, same lock and refusals | optional `type`, sent as that route's `type`. The panel's Create an EVP key button sends none     |
| `pix-webhook` | step 2, through `PUT /v1/banking/webhooks/pix-payments`, with its validation             | see below. Any other field is refused as the PUT refuses it                                      |

| `pix-webhook` field | Parsing                                                               | Left out                 |
|---------------------|-----------------------------------------------------------------------|--------------------------|
| `url`               | as the PUT                                                            | as the PUT               |
| `eventTypes`        | comma-separated, whitespace around each type stripped                 | empty: `*`               |
| `enabled`           | `true` or `false`                                                     | `true`                   |
| `auth`              | the auth type, sent as `{"type": ...}`, only `NONE` is supported      | no auth                  |
| `secret`            | refused                                                               |                          |

- The panel's Subscribe form carries `url` and `eventTypes`, filled from the current subscription. The step refuses an
  explicit reversal filter as the PUT does.
- `pix-webhook` never takes, generates or answers a secret. It keeps the active secret (a subscription PUT's, else
  `webhookSecret`). Where neither exists it refuses and writes nothing, because a PUT would generate a secret this
  route never shows: set `webhookSecret` on the Configuration screen, or subscribe through the provider API, which
  answers the generated secret once.
- An Autra refusal is `422` `Autra Banking answered HTTP <status>: <body>`. An account without a Banking identity is
  `422` with the not-configured summary. Another step is `404`, naming both. The trail records the step and the names of
  the fields sent, never their values.

Key suggestions: the Pix Banking screen's charge form suggests the `ACTIVE` keys of every account of the run, labelled
by account. The Start a payment screen, and `GET /__simulator/autra/originations` with `accountId` and a charge's
`startedAs`, suggest those of that one account. Any value is still sent. A key not active on the account is
`400 INVALID_PIX_KEY`.
