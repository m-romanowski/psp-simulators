# Worldline Maintenance Operations

Payment ids, capture, cancel, refund and the reads that follow them. Index: [README.md](README.md). Creating the
payment: [payments.md](payments.md). Status codes: [statuses.md](statuses.md).

No maintenance response example is published on any page or in the schema. The capture and cancel response bodies
below are reassembled from field `example:` values (inference).

## Payment Identifiers and the Operation List

- **Every maintenance operation mints a new `payment.id`** (published rule, "Status Changes"): "Once you perform such a
  maintenance operation, the payment.id of this transaction changes". Platform-driven status changes ("offline events")
  do not.
- Grammar `PAYID_PAYIDSUB` (published rule, "Decision matrix"). Examples `3066019730_0`, `3066019730_1` (schema),
  `4373719828_0` ("Decision matrix"). "use the full, intact payment.id". The increment is not to be relied on: "we
  strongly recommend not building your business operations around it."
- `GetPayment` "accepts only the original payment.id". `GetPaymentDetails` "accepts any payment.id from either the
  initial CreatePayment/CreateHostedCheckout request or subsequent maintenance operations."
- The operation list is `Operations` on `paymentDetailsResponse` (schema) and `operations` in the webhooks page's
  sample. Each entry is an `operationOutput` with its own `id`, `amountOfMoney`, `status`, `statusOutput`.
- Capture and refund ids are payment ids (`captureResponse.id`, `refundResponse.id`, both `$ref` `paymentId`). There is
  no `capture_` or `refund_` namespace. `captureId` exists only as a `refundRequest` field, "only necessary for
  Paypal/PostfinancePay multi-capture payments."

Vendor walkthrough (published example, "Status Changes"):

| `payment.id`  | operation or status change                                                            | `statusCode` |
|---------------|---------------------------------------------------------------------------------------|--------------|
| `payment.id1` | authorisation via `CreatePayment` / `CreateHostedCheckout`, webhook `payment.created` | `5`          |
| `payment.id2` | capture via `CapturePayment`, webhook `payment.capture_requested`                     | `91`         |
| `payment.id2` | platform confirms the capture, webhook `payment.captured`                             | `9`          |
| `payment.id3` | refund via `RefundPayment`, webhook `refund.refund_requested`                         | `81`         |
| `payment.id3` | platform confirms the refund, webhook `payment.refunded`                              | `8`          |

Simulator: the control read `GET /__simulator/worldline/state/{anyIdentifier}` resolves any id a payment has answered
to and reports `addressedBy` and `answersTo` beside `providerObjectId`
([No Worldline Read Route](README.md#no-worldline-read-route)).

## Capture Payment

`POST /v2/{merchantId}/payments/{paymentId}/capture`

```json
{
  "amount": 5000,
  "isFinal": true
}
```

`amount` is a bare integer at the root. This is the one maintenance route without `amountOfMoney`.

Response `201` (published schema, `captureResponse`):

```json
{
  "captureOutput": { "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" } },
  "status": "CAPTURE_REQUESTED",
  "statusOutput": { "statusCode": 91 },
  "id": "3066019730_1"
}
```

`captureStatusOutput` publishes only `statusCode`. The simulator's landing status is `worldline.capture-landing`
([Capture Landing](statuses.md#capture-landing)).

- Only from `PENDING_CAPTURE`: "This API allows multiple, partial captures of the authorized funds."
- "The amount can be lower than the amount that was authorized, but not higher."
- Omitted `amount`: "the full amount will be captured and the request will be final. If the full amount is captured, the
  request will also be final." (published schema). "If left empty, our platform will capture the full original amount."
  (published rule, "Capture payments"). Neither says what an omitted amount captures after a partial capture.
- `isFinal` defaults to `false` ("The transaction will remain open for subsequent (partial) capture requests"). `true`
  means "The transaction will be closed for any further capture requests."
- Partial capture needs `PRE_AUTHORIZATION`. Otherwise the simulator answers `ACTION_NOT_ALLOWED_ON_TRANSACTION`.
- Asynchronous capture: `CAPTURE_REQUESTED` at `4`, `91`, `92` or `99`.
- A rejected capture (`93`, "Your acquirer declined your data capture request.") is **not terminal**: "The global status
  of the transaction will remain in statusOutput.statusCode=5 . Therefore, you can retry the operation at a later point."

Simulator:

- An `amount` over the capturable remainder is `400` `INVALID_VALUE` naming `amount`.
- An omitted `amount` is the full original amount (published rule, read literally: "our platform will capture the full
  original amount"), checked against the remainder like a sent one. After a partial capture less than that remains, so
  the answer is `400` `INVALID_VALUE` naming `amount` and nothing is captured (`CapturePayment.theAnswerItWouldGive`).
- A capture of a payment not awaiting capture is `400` `ACTION_NOT_ALLOWED_ON_TRANSACTION`, not the cancel route's `409`.
- See [Scenario Refusals](#scenario-refusals) for a refused capture.

## Cancel Payment

`POST /v2/{merchantId}/payments/{paymentId}/cancel`

```json
{
  "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" },
  "isFinal": true
}
```

The schema and SDK samples put `amountOfMoney` at the root. The maintenance page's property table labels it
`order.amountOfMoney`. The simulator reads either. Both with different values are refused, because no precedence is
published.

Response `200`, the one maintenance route that wraps a payment (`cancelPaymentResponse`):

```json
{
  "payment": {
    "id": "3066019730_1",
    "status": "CANCELLED",
    "statusOutput": { "statusCategory": "PENDING_MERCHANT", "statusCode": 61 }
  }
}
```

Published:

- Partial cancel only under `PRE_AUTHORIZATION`. Omitted `amountOfMoney`: "our platform will cancel the full original
  amount." `isFinal` defaults to `false`.
- Outcomes:
  - `CANCELLED` / `PENDING_MERCHANT` / `61` ("Author. deletion waiting") or `62` ("Author. deletion uncertain"), each
    resolving to `6` or `63`
  - `CANCELLED` / `UNSUCCESSFUL` / `6`
  - `CANCELLATION_REJECTED` / `UNSUCCESSFUL` / `63` (`CancelPayment` table)

  The `GetPayment` / `CreatePayment` table puts `61` and `62` under `UNSUCCESSFUL`, and the statuses page's 'Property
  "status"' ties `CANCELLED` to `1` only ([both](statuses.md#where-worldlines-publications-disagree)).
- **Cancellation is not terminal**: code `63`, "The payment reverts to its previous state.", "The payment remains
  authorised.", "Your customer can try to cancel the payment again."
- A just-captured payment is undone through the refund route's deletion branch, not cancel.
- A payment closed by a capture or cancellation answers `409` "Cancellation is not allowed because payment is closed".

Simulator:

- A cancel lands at `CANCELLED` / `UNSUCCESSFUL` / `6`, the settled code, and never at `61` or `62`: the two published
  ways a caller learns how a `61` resolved, the webhook and `GET .../details`, are both unserved
  (`CancelPayment.A_CANCELLATION_LANDS_AT_THE_SETTLED_CODE`).
- A cancel naming any amount other than the remaining authorized amount is answered `400` `ACTION_NOT_ALLOWED_ON_TRANSACTION`,
  although Worldline publishes partial cancellation under `PRE_AUTHORIZATION`. This simulator's monetary ledger has an
  `AUTHORIZATION`, a `CAPTURE` and a `REFUND` and no operation that lowers an authorization without capturing
  (`CancelPayment.THIS_SLICE_CANCELS_IN_FULL_ONLY`). A cancel naming the whole remainder, or no amount, is served, also
  after a partial capture.
- Every accepted cancel closes the authorization. `isFinal` is not read.
- The `409` answers every payment not awaiting capture, including a declined payment and a `SALE`. It carries `errors.id`
  `ACTION_NOT_ALLOWED_ON_TRANSACTION` and no `errorCode`.
- See [Scenario Refusals](#scenario-refusals) for a refused cancel.

## Scenario Refusals

A scenario rule may refuse a capture or a cancel by naming `93` or `63` (either code on either route), or a
`CreatePayment` decline code (`WorldlineErrors.theCodesAScenarioMayName`).

| Rule names                 | Capture                                                                                   | Cancel                                                                   |
|----------------------------|-------------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| `93` or `63`               | `201` `REJECTED_CAPTURE` / `93`. `captureOutput.amountOfMoney` is the authorized total     | `200` `CANCELLATION_REJECTED` / `UNSUCCESSFUL` / `63`                    |
| a decline code             | `400` `errorResponse`, `PAYMENT_PLATFORM_ERROR`, `ACTION_NOT_ALLOWED_ON_TRANSACTION`, the rule's `errorCode` | the same                                         |

A `93` or `63` mints a new `payment.id` and leaves the payment at `PENDING_CAPTURE` / `PENDING_MERCHANT` / `5`, as the
vendor publishes for both refusals.

## Refund Payment

**Not served.** `POST /v2/{merchantId}/payments/{paymentId}/refund`

```json
{
  "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" }
}
```

Response `201` (`refundResponse`, not wrapping a payment. `statusOutput` is an `orderStatusOutput` with `isCancellable`
only):

```json
{
  "refundOutput": { "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" } },
  "status": "REFUND_REQUESTED",
  "statusOutput": {
    "statusCategory": "PENDING_CONNECT_OR_3RD_PARTY",
    "statusCode": 81,
    "isCancellable": false
  },
  "id": "3066019730_2"
}
```

- Only after code `9`: "You can reimburse successfully processed payments (which have status.Output.statusCode=9 )."
  Too early is `50001127`: "you have tried to refund a payment before the original payment has been fully captured."
- Omitted `amountOfMoney`: "our platform will refund the full original amount."
- Repeated partial refunds "as long as the total amount to be refunded does not exceed the total amount that was paid."
- Operation limits ("Operation limits"): soft `50000429`, "limited to one every 30 minutes". Hard `50000430`, "the
  transaction has reached the maximum number of allowed operations". Counts unpublished: "building your mechanism ...
  around the error codes 50000429 / 50000430 , and not around the number of operations performed."
- `400` and `404` answer `refundErrorResponse`, whose `refundResult` is deprecated ("not used by any payment product").
- **Refund or deletion** (code `9`): "the payment will be either refunded (statusOutput.statusCode=81 ) or deleted
  (statusOutput.statusCode=71 )" depending on whether the acquirer has transferred funds. No field exposes the trigger.

| Code | Name                        | Published                                                                     |
|------|-----------------------------|-------------------------------------------------------------------------------|
| `71` | Payment deletion pending    | a refund of a transaction that "has just recently received" `9`. Resolves to `7` or `73` |
| `72` | Payment deletion uncertain  | technical-failure counterpart. Resolves to `7` or `73`                        |
| `7`  | Payment deleted             | "This is a final status."                                                     |
| `73` | Payment deletion refused    | "This is a final status. No further actions are possible."                    |

## Maintenance State Rules

Published walk under `PRE_AUTHORIZATION`:

| Step                                            | Result                                                                   |
|-------------------------------------------------|--------------------------------------------------------------------------|
| authorize 5000                                  | `PENDING_CAPTURE`, `5`                                                   |
| capture 2000, `isFinal=false`                   | captured 2000, 3000 capturable and cancellable                           |
| capture 3000, `isFinal=true`                    | captured 5000, `CAPTURED`                                                |
| cancel 3000, `isFinal=true`, before full capture | remaining hold released, no further capture                             |
| refund 1000 after capture                       | refunded 1000, 4000 refundable                                           |
| full refund                                     | `REFUNDED` at `8` or `85`, or the deletion branch to `7`                 |
| refused refund (`83`, "Refund refused")         | stays at `9`: "you can retry the operation at a later point"             |
| any maintenance after final close               | `ACTION_NOT_ALLOWED_ON_TRANSACTION`: "a maintenance operation that is not allowed for this specific transaction" |

Every step mints a new `payment.id`. Amounts are recoverable from `GET .../details`.

Simulator: of that walk, the capture and cancel steps are served ([Cancel Payment](#cancel-payment)) and no route
reaches the refund steps: `WorldlineApiController` maps five routes and none of them refunds. Every payment reports
`refundsAccepted` `false` (`WorldlinePayment.refundsAccepted`). A captured one reports
`derivedBalances.refundableRemainder` equal to the captured amount.

## Payment Reads

**Not served.** A client has no Worldline route to read a payment back
([No Worldline Read Route](README.md#no-worldline-read-route)).

### Get Payment

`GET /v2/{merchantId}/payments/{paymentId}`: `200` `paymentResponse`, or `404` `errorResponse` with `errors.id`
`UNKNOWN_PAYMENT_ID`. Original id only: "For capture operations, you must use Get Captures or Get Payment Details. For
refund operations, you must use Get Refunds or Get Payment Details." Carries `statusOutput.isCancellable`,
`isAuthorized`, `isRefundable` (`paymentStatusOutput`), and a single `operationOutput`, not a list.

### Get Payment Details

`GET /v2/{merchantId}/payments/{paymentId}/details`: `200` `paymentDetailsResponse`, or `404`. Accepts any id, returns
the full operation list, and "The displayed item is always the last final transaction's status." "Send
GetPaymentDetails requests to keep an eye on the number of performed maintenance operations per transactions."

### Get Captures and Get Refunds

`GET /v2/{merchantId}/payments/{paymentId}/captures` and `.../refunds`: `200` only (`capturesResponse`,
`refundsResponse`). No error response declared. "An HTTP 200 response is returned if the payment was found, even if no
captures were performed on it."
