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
| `REJECTED_CAPTURE` (`93`)                        | `READY_FOR_CAPTURE`. Answered only, never stored: a refused capture leaves `PENDING_CAPTURE` and records no capture ([Scenario Refusals](maintenance-operations.md#scenario-refusals)) |
| unrecognized                                     | `UNKNOWN`                                                                                    |

- `WorldlineStatus.normalizedPaymentStatus` carries a case for `CREATED`, `PENDING_CAPTURE`, `CAPTURE_REQUESTED`,
  `CAPTURED`, `REJECTED`, `REJECTED_CAPTURE`, `CANCELLED` and `CANCELLATION_REJECTED`, and answers `UNKNOWN` for every
  other native value.
- `REDIRECTED`, `REFUND_REQUESTED` and `REFUNDED` are published by Worldline and produced by no route of this
  simulator, which is why each falls to `UNKNOWN`.
- No route writes a Worldline refund ([Maintenance State Rules](maintenance-operations.md#maintenance-state-rules)),
  so `CAPTURED` is always `SUCCEEDED`, and no Worldline payment carries `PARTIALLY_REFUNDED` or `REFUNDED`.
- The codes in brackets are those of the `GetPayment` / `CreatePayment`, `CancelPayment` and `RefundPayment` /
  `GetRefunds` tables. Other Worldline publications disagree:
  [Where Worldline's Publications Disagree](#where-worldlines-publications-disagree).

Monetary qualifiers, from the operation list:

- captured below authorized, remainder open (after `isFinal=false`): `PARTIALLY_CAPTURED`. Worldline publishes no native
  status for this. The label needs `PRE_AUTHORIZATION`,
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

Per-resource tables:

- `RefundPayment` / `GetRefunds`:
  - `REJECTED` / `UNSUCCESSFUL` / `73`, `83`
  - `REFUND_REQUESTED` / `PENDING_CONNECT_OR_3RD_PARTY` / `71`, `72`, `81`, `82`
  - `REFUNDED` / `REFUNDED` / `7`, `8`, `85`
- `CapturePayment` / `GetCapture`:
  - `REJECTED_CAPTURE` / `93`
  - `CAPTURE_REQUESTED` / `4`, `91`, `92`, `99`
  - no category column and no successful status
- `CancelPayment`:
  - `CANCELLED` / `PENDING_MERCHANT` / `61`, `62`
  - `CANCELLATION_REJECTED` / `UNSUCCESSFUL` / `63`
  - `CANCELLED` / `UNSUCCESSFUL` / `6`
- `GetHostedCheckoutStatus`:
  - `REDIRECTED` / `PENDING_PAYMENT` / `0`, `46`
  - `CAPTURE_REQUESTED` / `PENDING_CONNECT_OR_3RD_PARTY` / `4`, `91`, `92`, `99`
  - `REFUND_REQUESTED` / `REVERSED` / `81`, `82`
  - `REFUNDED` / `REVERSED` / `7`, `8`, `85`

The `GetPayment` / `CreatePayment` table has no `CAPTURE_REQUESTED`, `REFUND_REQUESTED` or `REFUNDED` row.

`CANCELLATION_REJECTED` (`63`) is on the statuses page and in **no schema enum**. The mapping knows it.

Code `85`, "Refund processed by merchant": "All refunded transactions for all payment methods going through our
acquiring services will reach this status instead of status 8."

## Where Worldline's Publications Disagree

Published rule unless marked.

| Subject                         | One publication                                                                 | The other                                                                                 |
|---------------------------------|---------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------|
| codes of `CANCELLED`            | statuses page, `GetPayment` / `CreatePayment`: `1`, `6`, `61`, `62`, `64`, `75`, `96` | statuses page, 'Property "status"': "Applicable only for transactions reaching statusOutput.statusCode=1." |
| category of `CANCELLED` `61`, `62` | `GetPayment` / `CreatePayment`: `UNSUCCESSFUL`                              | `CancelPayment`: `PENDING_MERCHANT`                                                      |
| category of `REDIRECTED`        | `GetPayment` / `CreatePayment`: `PENDING_CONNECT_OR_3RD_PARTY`, `46`            | `GetHostedCheckoutStatus`: `PENDING_PAYMENT`, `0`, `46`                                   |
| category of `REFUND_REQUESTED`  | `RefundPayment` / `GetRefunds`: `PENDING_CONNECT_OR_3RD_PARTY`, `71`, `72`, `81`, `82` | `GetHostedCheckoutStatus`: `REVERSED`, `81`, `82`                                  |
| category of `REFUNDED`          | `RefundPayment` / `GetRefunds`: `REFUNDED`                                      | `GetHostedCheckoutStatus`: `REVERSED`                                                     |
| status of code `9`              | statuses page, `GetPayment` / `CreatePayment`: `CAPTURED` / `COMPLETED`         | "Authorisation and Direct Sale", row "Direct sale": `PENDING_CAPTURE` / `PENDING_MERCHANT` ([Capture Landing](#capture-landing)) |
| code of `payment.created`       | webhooks page, "Messages" (published example): `CREATED` / `0`                 | webhooks page, "Status Changes": `5` ([Envelope and Events](webhooks.md#envelope-and-events)) |

## Capture Landing

A successful capture is published four ways, with three answers:

| Publication                                                       | Status              | Category           | Code                  | Setting value            |
|-------------------------------------------------------------------|---------------------|--------------------|-----------------------|--------------------------|
| statuses page, `GetPayment` / `CreatePayment` table               | `CAPTURED`          | `COMPLETED`        | `9`                   | `CAPTURED_9` (default)   |
| `GetHostedCheckoutStatus` sample                                  | `CAPTURED`          | `COMPLETED`        | `9`                   | `CAPTURED_9`             |
| statuses page, `CapturePayment` / `GetCapture` table. Prose for code `5`: "The subsequent status will be statusOutput.statusCode=91" | `CAPTURE_REQUESTED` | none published | `91` (of `4`, `91`, `92`, `99`) | `CAPTURE_REQUESTED_91` |
| "Authorisation and Direct Sale" page, "Authorisation mode", row "Direct sale": "status="PENDING_CAPTURE" / statusOutput.statusCategory="PENDING_MERCHANT" / statusOutput.statusCode=9" | `PENDING_CAPTURE` | `PENDING_MERCHANT` | `9` | `PENDING_CAPTURE_9` |

`CAPTURE_REQUESTED_91` answers category `PENDING_MERCHANT`, a simulator decision.

## `statusCategory` and `REVERSED`

The statuses page defines seven categories (`CREATED`, `UNSUCCESSFUL`, `PENDING_PAYMENT`, `PENDING_MERCHANT`,
`PENDING_CONNECT_OR_3RD_PARTY`, `REFUNDED`, `COMPLETED`) without `REVERSED`. Its own tables and the schema's
`statusCategoryValue` enum use `REVERSED`. Unresolved. The simulator emits no `REVERSED`.
