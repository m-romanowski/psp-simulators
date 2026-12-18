# Tranzila Status Mapping and Error Shape

## Status Mapping

Tranzila has no status field. Every transaction is an object of its own. Its native status is
`<txn_type>[ <verify_mode>] <processor code>` (`debit 000`, `verify 5 777`). Every row is a simulator decision.

| Native                                                   | Normalized                                     |
|----------------------------------------------------------|------------------------------------------------|
| `debit` approved                                         | `SUCCEEDED`                                    |
| `verify` `2` approved                                    | `SUCCEEDED` (a card checked, nothing held)     |
| `verify` `5` approved, live                              | `READY_FOR_CAPTURE`                            |
| `verify` `5` past `tranzila.j5-validity`, or reversed     | `CANCELLED`                                    |
| `verify` `5` forced                                      | `SUCCEEDED`                                    |
| original with a credit below its amount / equal to it    | `PARTIALLY_REFUNDED` / `REFUNDED`              |
| cancelled `debit`                                        | `CANCELLED`                                    |
| 3-D Secure challenge `challenge awaiting the payer`, `challenge passed, not completed`, `challenge failed, not completed` | `NOT_INITIALIZED` |
| 3-D Secure challenge completed                           | the native and normalized status of the transaction it made, or of the duplicate it answered |
| any decline, `900`                                       | `FAILED`                                       |
| `force`, `credit`, `reversal`, `cancel` approved / declined | `SUCCEEDED` / `FAILED`                      |
| cancelled `force` or `credit`                            | `CANCELLED`                                    |
| payment page waiting for its payer (`awaiting the payer`) | `NOT_INITIALIZED`                             |
| payment page left (`left without paying`)                | `CANCELLED`                                    |
| payment page paid or declined                            | the native and normalized status of the transaction it made. `K` pages `K <Response>`, `SUCCEEDED`. If a run reset removes the transaction between a screen's read of the page and of its transaction: `paid` `SUCCEEDED`, `declined` `FAILED` |

- A `force`, `credit`, `reversal` or `cancel` has its own `transaction_id` and an empty ledger, and relates to its
  original by `reference_txn_id`. The original's ledger operations name it in `createdObjectId`.
- A payment is no longer refundable once it has a `credit`, approved or cancelled, or once it is cancelled or declined.
  A declined `credit` does not count.
- An original whose `credit` was cancelled returns to its normalized status before the credit, with `refundsAccepted`
  `false`.

## Error Shape

| Host / route                          | Failure                                     | Body                                                                                       | Evidence                       |
|---------------------------------------|---------------------------------------------|--------------------------------------------------------------------------------------------|--------------------------------|
| `api.tranzila.com` create, complete   | application error                           | `200`, `{"error_code": 20112, "message": "…"}` (integer). Codes: [Application Error Codes](card-api.md#application-error-codes) | published schema               |
| `api.tranzila.com` create, complete   | `400` `20001` Invalid JSON Format, `20004` JSON Schema mismatch. `20003` Invalid JSON Schema is published and never answered | `Error` schema: `{"error_code": "20004", "message": "…"}` (string) | published schema               |
| `api.tranzila.com` create, complete   | `401` `20000` Authentication failed, `20002` Authorization failed | `Error` schema                                                       | published schema               |
| `api.tranzila.com` under Tranzila's namespaces | unknown address `404`, wrong method `405` | `{"error_code":"404","message":"The specified resource was not found"}`, `{"error_code":"405","message":"This address does not answer this HTTP method"}` | simulator decision: Tranzila publishes nothing for an unserved path or an unanswered method. The `404` text is the one the create operation declares for a resource not found |
| `/v1/transactions`                    | auth, schema                                | as create (only `200` is declared)                                                         | simulator decision             |
| `report.tranzila.com`                 | unknown address `404`, wrong method `405`   | `{"error":"Not Found","message":"The specified resource was not found"}`, `{"error":"Method Not Allowed","message":"This address does not answer this HTTP method"}` | simulator decision: nothing is published for an unserved path or method |
| `/v2/handshake/create`                | `400`, `401`                                | `error_code` equal to the HTTP status                                                      | published example              |
| under `/v2/handshake/create`          | unknown address `404`, wrong method `405`  | the handshake's shape, `{"error_code":404,"message":"The specified resource was not found"}`, `405` with "This address does not answer this HTTP method" | simulator decision: nothing is published for an unserved path or method |
| `report.tranzila.com`                 | `400`, `401`                                | `{"error":"Bad Request","message":"terminal_name is required."}`, `{"error":"Unauthorized","message":"Invalid access token. …"}`. Another `400` names its reason in `message`, and a `401` adds its reason after the published sentence | published example. The other messages simulator decision |
| payment page, Hosted Fields frames, 3-D Secure challenge | refusal                  | a simulator-written HTML page under the page's own policy and `Cache-Control: no-store`, also for an unknown address or a wrong method under `/tranzila/directng`, `/tranzila/hf` and `/tranzila/3ds`: `404` no such terminal, page, challenge or wallet, `400` a parameter or a `thtk` refused, `422` a payment refused (the page stays open), `409` being completed by another submission, `410` already completed or a challenge already answered | simulator decision |
| Hosted Fields charge                  | refusal                                     | `200`, `errors` ([Errors](hosted-fields.md#errors))                                         | published rule, simulator decision |

The `Error` schema's `'response '` key (trailing space) is not answered: it is not required.
