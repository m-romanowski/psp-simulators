# Grow Status Codes and Normalized Mapping

The native `statusCode` values Grow publishes or shows, which ones the simulator writes (`GrowNativeStatus`), and the
normalized state each condition maps to. Evidence classes: [README](README.md#evidence-classes).

## Native Status Codes

Published enumeration (rule, parameter-mapping): `4` Canceled before transmission, `2` paid, `9` Transaction denied, `6`
Refund transaction, `0` Not paid. It has no `3` and no `11`.

| Code | Hebrew `status`  | In enumeration | In examples                                                                      | Simulator emits                 |
|------|------------------|----------------|----------------------------------------------------------------------------------|---------------------------------|
| `0`  | `לא שולם`        | yes            | the zeroed process row                                                           | unpaid process                  |
| `2`  | `שולם`           | yes            | lookups, token charge, settle, the callback of an immediately charged process    | settled or charged              |
| `3`  | `תשלום שזוכה`    | no             | the refund response                                                              | refund row                      |
| `11` | `עסקה מושהית`    | no             | the J4/J5 and token-only callbacks                                               | hold, saved token, expired hold |
| `4`  | none             | yes            | never                                                                            | never                           |
| `6`  | none             | yes            | never (conflicts with `3` for a refund)                                          | never                           |
| `9`  | none             | yes            | never                                                                            | never                           |

The simulator emits example values over enumeration values, and never a code that appears in neither. The four codes
it writes are `0`, `2`, `3` and `11`; `4`, `6` and `9` are reached by no fixture and no scenario. There is no published
`statusCode` for a decline, an expired hold (only `803`), or a partly refunded transaction.

## Expected Normalized Mapping

| Condition                                          | Normalized                                        |
|----------------------------------------------------|---------------------------------------------------|
| created process, abandoned process (row `0`)       | `NOT_INITIALIZED`                                 |
| paid hold (`chargeType=2`), `11`                   | `READY_FOR_CAPTURE`                               |
| token saved (`chargeType=3`), `11`                 | `SUCCEEDED`                                       |
| stored-card charge or settle, `2`                  | `SUCCEEDED`                                       |
| hold past `automaticVoidAfter`                     | `CANCELLED`                                       |
| settle then full refund, or settle then void (`3`) | `REFUNDED`                                        |
| partial refund                                     | `PARTIALLY_REFUNDED`, derived from the operations |
| decline or failed process                          | `FAILED`, with no `retryWithAnotherSource`        |
| unknown or malformed callback                      | `UNKNOWN` or rejected                             |

- A partial refund needs clock control, because a same-day partial refund is `130`
  ([Refund Transaction](refunds.md#refund-transaction),
  [Time Travel / Clock Control](../../core/testing-support-features.md#time-travel--clock-control)).
- There is no `PARTIALLY_CAPTURED` for Grow, because the fate of an unsettled remainder is unpublished.
- A registered card never expires, while its 1-unit `11` transaction looks like a hold. The two are not reconciled.
- After one refund on the default allowance, the transaction stays `PARTIALLY_REFUNDED` with `refundsAccepted` false.
  An unsettled hold reports `refundableRemainder` 0.
