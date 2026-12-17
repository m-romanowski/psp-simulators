# Worldline Statuses

How native statuses map to the normalized vocabulary, and the status codes Worldline publishes. Index:
[README.md](README.md). Shared vocabulary:
[Common Normalized State Vocabulary](../../core/README.md#common-normalized-state-vocabulary).

## Status Mapping

| Native                                           | Normalized                                                                                   |
|--------------------------------------------------|----------------------------------------------------------------------------------------------|
| `CREATED`, `CAPTURE_REQUESTED`                   | `PROCESSING`                                                                                 |
| `AUTHORIZATION_REQUESTED`                        | `UNKNOWN`                                                                                    |
| `PENDING_CAPTURE`                                | `READY_FOR_CAPTURE`                                                                          |
| `CAPTURED`                                       | `SUCCEEDED`                                                                                  |
| `REFUNDED` (`7`, `8`, `85`)                      | `UNKNOWN`                                                                                    |
| `REFUND_REQUESTED` (`71`, `72`, `81`, `82`)      | `UNKNOWN`                                                                                    |
| `CANCELLED`                                      | `CANCELLED`                                                                                  |
| `CANCELLATION_REJECTED` (`63`)                   | `READY_FOR_CAPTURE` (inference: "The payment remains authorised.")                           |
| `REDIRECTED` (`46`)                              | `UNKNOWN`                                                                                    |
| `REJECTED`                                       | `FAILED`                                                                                     |
| `REJECTED_CAPTURE` (`93`)                        | `READY_FOR_CAPTURE`; the capture operation is `FAILED`                                       |
| unrecognized                                     | `UNKNOWN`                                                                                    |

- `WorldlineStatus.normalizedPaymentStatus` carries a case for `CREATED`, `PENDING_CAPTURE`, `CAPTURE_REQUESTED`,
  `CAPTURED`, `REJECTED`, `REJECTED_CAPTURE`, `CANCELLED` and `CANCELLATION_REJECTED`, and answers `UNKNOWN` for every
  other native value. It maps each native value to one normalized state, so no scenario chooses between `PROCESSING`
  and `UNKNOWN` for an in-flight status.
- `REDIRECTED`, `REFUND_REQUESTED` and `REFUNDED` are published by Worldline and produced by no route of this
  simulator, which is why each falls to `UNKNOWN`.
- Refunds: Worldline qualifies a captured payment by what has been refunded against it: a full refund resolves to
  `REFUNDED` at `8` or `85`, or through the deletion branch to `7`, and a refused refund (`83`) leaves the payment at
  `9`. This simulator writes no Worldline refund through any route (`WorldlineApiController`) and answers
  `refundsAccepted` `false` on every payment (`WorldlinePayment.refundsAccepted`). So a `CAPTURED` payment here is
  `SUCCEEDED`, no refund total qualifies it, and no Worldline payment of this simulator carries `PARTIALLY_REFUNDED` or
  `REFUNDED`.

Monetary qualifiers, from the operation list:

- captured below authorized, remainder open (after `isFinal=false`): `PARTIALLY_CAPTURED`. Worldline publishes no native
  status for this; the label needs `PRE_AUTHORIZATION`,
- captured equal to authorized, or `isFinal=true`: `SUCCEEDED` under the default landing `CAPTURED_9`.

A closing capture takes its landing's native status, so with `worldline.capture-landing` set to `CAPTURE_REQUESTED_91`
it normalizes to `PROCESSING` and with `PENDING_CAPTURE_9` to `READY_FOR_CAPTURE` rather than `SUCCEEDED`
(`CapturePayment.captured`, `WorldlineCaptureLanding`, `WorldlinePayment.normalizedStatus`).

## Published Statuses

`GetPayment` / `CreatePayment` outcomes ("Possible outcomes"):

| Status                    | Category                       | Codes                                |
|---------------------------|--------------------------------|--------------------------------------|
| `CREATED`                 | `CREATED`                      | `0`                                  |
| `CANCELLED`               | `UNSUCCESSFUL`                 | `1`, `6`, `61`, `62`, `64`, `75`, `96` |
| `REJECTED`                | `UNSUCCESSFUL`                 | `2`, `57`, `59`, `73`, `83`          |
| `REJECTED_CAPTURE`        | `UNSUCCESSFUL`                 | `93`                                 |
| `REDIRECTED`              | `PENDING_CONNECT_OR_3RD_PARTY` | `46`                                 |
| `PENDING_CAPTURE`         | `PENDING_MERCHANT`             | `5`, `56`                            |
| `AUTHORIZATION_REQUESTED` | `PENDING_CONNECT_OR_3RD_PARTY` | `50`, `51`, `55`                     |
| `CAPTURED`                | `COMPLETED`                    | `9`                                  |
| `REFUND_REQUESTED` (on the payment) | `REVERSED`           | `81`, `82`                           |
| `REFUNDED` (on the payment) | `REVERSED`                   | `7`, `8`, `85`                       |

Per-resource tables:

- `RefundPayment` / `GetRefunds`: `REJECTED` / `UNSUCCESSFUL` / `73`, `83`; `REFUND_REQUESTED` /
  `PENDING_CONNECT_OR_3RD_PARTY` / `71`, `72`, `81`, `82`; `REFUNDED` / `REFUNDED` / `7`, `8`, `85`,
- `CapturePayment` / `GetCapture`: `REJECTED_CAPTURE` / `93`; `CAPTURE_REQUESTED` / `4`, `91`, `92`, `99`; no category
  column and no successful status,
- `CancelPayment`: `CANCELLED` / `PENDING_MERCHANT` / `61`, `62`; `CANCELLATION_REJECTED` / `UNSUCCESSFUL` / `63`;
  `CANCELLED` / `UNSUCCESSFUL` / `6`.

`CANCELLATION_REJECTED` (`63`) is on the statuses page and in **no schema enum**; the mapping knows it.

Code `85`, "Refund processed by merchant": "All refunded transactions for all payment methods going through our
acquiring services will reach this status instead of status 8."

## What a successful capture lands in: four publications, three answers

| Publication                                                       | Status              | Category           | Code                  | Setting value            |
|-------------------------------------------------------------------|---------------------|--------------------|-----------------------|--------------------------|
| statuses page, `GetPayment` / `CreatePayment` table               | `CAPTURED`          | `COMPLETED`        | `9`                   | `CAPTURED_9` (default)   |
| `GetHostedCheckoutStatus` sample                                  | `CAPTURED`          | `COMPLETED`        | `9`                   | `CAPTURED_9`             |
| statuses page, `CapturePayment` / `GetCapture` table; prose for code `5`: "The subsequent status will be statusOutput.statusCode=91" | `CAPTURE_REQUESTED` | none published | `91` (of `4`, `91`, `92`, `99`) | `CAPTURE_REQUESTED_91` |
| "Authorisation mode": "status="PENDING_CAPTURE" / statusOutput.statusCategory="PENDING_MERCHANT" / statusOutput.statusCode=9" | `PENDING_CAPTURE` | `PENDING_MERCHANT` | `9` | `PENDING_CAPTURE_9` |

`CAPTURE_REQUESTED_91` answers category `PENDING_MERCHANT`, a simulator decision.

## `statusCategory` and `REVERSED`

The statuses page defines seven categories (`CREATED`, `UNSUCCESSFUL`, `PENDING_PAYMENT`, `PENDING_MERCHANT`,
`PENDING_CONNECT_OR_3RD_PARTY`, `REFUNDED`, `COMPLETED`) without `REVERSED`; its own tables and the schema's
`statusCategoryValue` enum use `REVERSED`. Unresolved; the simulator emits no `REVERSED`.
