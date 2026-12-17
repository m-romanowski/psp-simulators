# Pix Banking Account Setup

## Account Configuration

`PUT /__simulator/autra/config` configures an already opened Pix Banking account. The provider is `autra`, with the same
OAuth endpoint and credentials used by acquiring.

| Configuration field        | Requirement                           | Meaning                                                        |
|----------------------------|---------------------------------------|----------------------------------------------------------------|
| `clientId`, `clientSecret` | always required                       | the credential exchanged for a bearer token                    |
| `documentId`               | always required                       | the merchant's digits-only document                            |
| `bankingAccountUuid`       | together with `tenantId`              | one already opened Banking account, a canonical lowercase UUID |
| `tenantId`                 | together with `bankingAccountUuid`    | the Banking tenant identity, a canonical lowercase UUID        |
| `ownerId`                  | required with Banking, only with it   | the Banking account owner, free text                           |
| `incubating`               | optional                              | announced Autra features this account already behaves by       |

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

`ownerId` and `documentId`:

- `ownerId` is sent as the `ownerId` of every `pix_reversal.completed` event, and `documentId` as its `userDocument`,
  the CPF or CNPJ of the Banking account owner, who is the merchant and not the payer. Both sources are simulator
  decisions. Autra's example carries both fields.
- Requiring `ownerId` with the Banking identity, and `documentId` on every account, is a simulator decision. `ownerId`
  is stripped.
- Both change at any time, including while the account holds Banking state, and apply to the events built afterwards.

Acquiring on a Banking account:

- Every account configures acquiring through `documentId`, and Banking through `bankingAccountUuid`, `tenantId` and
  `ownerId` when it uses Banking. Simulator decision, because Autra has not said a Banking account has an acquiring
  establishment. A Banking account's bearer therefore also opens acquiring sessions, and the account appears in Pix
  Checkout, acquiring originations and the payments read.
- Documents are unique per run, so two accounts of one run need distinct documents.
- `autra.merchant-not-found-status` applies to document mismatches.
- A database that holds a Banking account without an owner, or an account without a document, cannot apply the schema
  this simulator runs on and must be reset.

Identity, runs and reset:

- Each configured Autra account supports one Banking account and represents a separate tenant within its test run.
  `bankingAccountUuid` and `tenantId` must each be unique within that run.
- A single configuration request can exchange identities between accounts atomically. Conflicting concurrent writes are
  refused without partial changes.
- Different runs may reuse account labels, credentials and Banking identities. Requests with credentials shared by
  multiple runs require explicit run selection, using the standard `X-Simulator-Test-Run-Id` header or a route alias
  ([test-run resolution](../../../core/README.md#test-run-resolution)). Clients sharing a run and account share its
  state.
- Reset clears that run's sessions and execution state, retaining configuration. Removing an account releases its
  identity. Configuration creates no Banking keys, subscriptions or balance.
- Pairing exposes `AUTRA_BANKING_ACCOUNT_UUID`, `AUTRA_TENANT_ID` and `AUTRA_DOCUMENT_ID` alongside credentials. These
  fields are also available in the account form.

### Incubating Features

`incubating` lists, separated by commas, features Autra announced and has not confirmed live.

- Each listed feature behaves as Autra announced it. Unlisted, the account behaves as Autra describes its live service.
- A name the simulator does not incubate is refused, and so is any feature without `bankingAccountUuid` and `tenantId`,
  because every feature belongs to Banking.
- Changing the list is accepted at any time and applies from the next request.
- When Autra confirms a feature, or withdraws it, the feature leaves this list by a migration that removes it from the
  stored accounts and from the `autra_merchant_incubating` constraint, which admits exactly the features this simulator
  incubates. A confirmed feature becomes the default.

| Feature                 | Effect                                                                                                                       | Evidence                                                                                                                 |
|-------------------------|------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------|
| `reversal-correlation`  | `operationData` of `pix_reversal.completed` also carries `reversalId` and `idempotencyKey` ([Webhook](reversals.md#webhook)) | Autra announced both fields                                                                                              |
| `reversal-event-filter` | a `pix-payments` subscription may name `pix_reversal.completed` and `pix_reversal.received` in `eventTypes` ([filters](webhooks.md#event-filters)) | Autra announced the explicit `pix_reversal.completed` filter for its next deployment. Admitting `pix_reversal.received` under the same feature is a simulator decision |

## EVP Keys

| Method | Path                                        | Response                 |
|--------|---------------------------------------------|--------------------------|
| GET    | `/v1/banking/accounts/{accountId}/pix-keys` | `200`, `{"items":[...]}` |
| POST   | `/v1/banking/accounts/{accountId}/pix-keys` | `200`, the created key   |

Both routes require an OAuth bearer. `{accountId}` is the configured `bankingAccountUuid`. An unknown or foreign account
returns `404 ACCOUNT_NOT_FOUND`. The [Banking guide](https://autra.readme.io/reference/banking) specifies these routes
and response fields.

- POST accepts `{"type":"EVP"}`. Each call creates a new key with `type`, `value`, `status`, `accountId` and
  `createdAt`. `value` is a generated UUID, `status` is `ACTIVE`, and `createdAt` uses the run's clock at microsecond
  precision.
- GET initially returns an empty list.
- Keys persist in PostgreSQL and belong to one account in one run. Keys do not appear in Payments.
- Reapplying the same Banking identity preserves keys. Changing or removing that identity, or removing its account, is
  refused while keys exist. Reset the run first. Reset removes its keys, and reset `ALL` removes keys from all runs.

Simulator limits and error choices:

- Other types, missing type and non-string type return `400 INVALID_KEY_TYPE`.
- Extra fields, including `value` and `deviceId`, or an unreadable JSON object return `400 BAD_REQUEST`.
- Missing, invalid or expired bearers return `401` with `{"errors":[{"msg":"Invalid or expired bearer token."}]}`.
- Key removal and device authorization are not implemented.

## One-Time Setup

`GET /__simulator/autra/accounts/{accountId}/setup?testRunId=...` reads steps 1 and 2 of the Pix Banking guide for one
account and changes nothing. The Pix Banking screen shows the same in its Pix Banking setup panel, one block per
configured account. An app does both steps through the provider API, and so do the payer journeys. A tester can also do
each step from the panel, or through `POST /__simulator/autra/accounts/{accountId}/setup/{step}?testRunId=...`, which
answers the setup as read after the step.

Reading the setup:

- Step 1 lists each key with `value`, `type`, `status` and `createdAt`, oldest first. It is `DONE` when the account has
  a key. Every key the simulator creates is `ACTIVE`.
- Step 2 lists the subscription's `url`, `eventTypes`, `enabled`, `createdAt`, `updatedAt` and `signing secret`. It is
  `DONE` when the subscription is enabled and its `eventTypes` hold `*` or `pix_payment.received`, the condition under
  which a received payment is delivered. Without a subscription it is `TO_DO` and names the secret a PUT that leaves out
  `secret` would sign with.
- `signing secret` says only whether a secret is active and where it came from, the configured `webhookSecret` or a
  subscription PUT. A PUT that sent a secret and one that generated a secret both count as a subscription PUT. The
  value is never read back.
- The route answers for every account the run configures, and an account without a Banking identity answers `200`
  saying Pix Banking is not configured, with no step. An account the run does not configure is `404`. The balance route
  answers `404` for an account without a Banking identity.

Performing a step:

- `pix-key` is step 1. It creates an EVP key through the path of `POST /v1/banking/accounts/{accountId}/pix-keys`,
  under the same account lock and with its refusals. It needs no field, and a `type` field is sent as that route's
  `type`. The panel's Create an EVP key button sends none.
- `pix-webhook` is step 2. It subscribes `pix-payments` through the path of `PUT /v1/banking/webhooks/pix-payments`,
  with that route's validation. It takes `url`, `eventTypes`, `enabled` and `auth`:
  - `eventTypes` is separated by commas, the whitespace around each type is stripped, and left empty it is `*`.
  - `enabled` is `true` or `false`, and left out it is `true`, as on the PUT.
  - `auth` names the auth type and is sent as the PUT's `{"type": ...}`, so `NONE`, the only one this simulator
    supports, is accepted and left out it is no auth, as on the PUT.
  - Any other field is refused as the PUT refuses it. The panel's Subscribe form carries `url` and `eventTypes`, filled
    in from the current subscription.
  - The step refuses an explicit reversal filter as the PUT does ([Event Filters](webhooks.md#event-filters)).
- `pix-webhook` never takes, generates or answers a secret. It keeps the active signing secret, the one a subscription
  PUT set, otherwise the configured `webhookSecret`, as a PUT that leaves `secret` out does. Where neither exists it
  refuses and writes nothing, because a PUT would generate a secret that this route and the panel never show. Set
  `webhookSecret` on the Configuration screen, or subscribe through the provider API, which answers the generated
  secret once. A `secret` field is refused.
- An Autra refusal is `422` and reads `Autra Banking answered HTTP <status>: <body>`. An account without a Banking
  identity is refused `422` with the not-configured summary. A step other than `pix-key` and `pix-webhook` is `404`, and
  the answer names both. The trail records the step and the names of the fields sent, never their values.

Key suggestions: the Pix Banking screen's charge form suggests the `ACTIVE` keys of every account the run configures for
`pixKey`, each labelled with its account. The Start a payment screen, and `GET /__simulator/autra/originations` with
both `accountId` and a charge's `startedAs`, suggest the `ACTIVE` keys of that one account. Any other value is still
sent, and Autra answers `400 INVALID_PIX_KEY` for a key that is not active on the account.
