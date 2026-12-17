# Worldline Errors

The error envelope, the published HTTP statuses, the `errors.id` per scenario, and where the simulator writes its own
answer. Index: [README.md](README.md).

## Error Envelope

Published example, unknown payment id ("Error Notifications"):

```json
{
  "errorId": "4dac7acb-70c1-4917-80cd-068833fd8da5",
  "errors": [
    {
      "errorCode": "50001130",
      "category": "DIRECT_PLATFORM_ERROR",
      "code": "1002",
      "httpStatusCode": 404,
      "id": "UNKNOWN_PAYMENT_ID",
      "message": "UNKNOWN_PAYMENT_ID",
      "propertyName": "paymentId",
      "retriable": false
    }
  ]
}
```

- `errorResponse` requires `errorId` and `errors`. `aPIError` requires `errorCode` only.
- `code` is deprecated ("Deprecated: Use errorCode instead.", `x-deprecated-by: errorCode`). Both are digit strings:
  `code` "4- to 8-digit error code linked to errors.category", `errorCode` "8-digit error code linked to technical
  errors (for 5xxxxxxx errors) or transaction exceptions."
- `id` is the symbolic name ("a short human-readable message"). `INVALID_PAYMENT_ID` appears nowhere.
- `category`: `DIRECT_PLATFORM_ERROR` "indicating that a functional error has occurred in the platform",
  `PAYMENT_PLATFORM_ERROR` "indicating that a functional error has occurred in the payment platform", `IO_ERROR`
  "indicating that a technical error has occurred within the payment platform or between the payment platform and third
  party systems."
- `propertyName` is a JSonata query: "a.b selects the value of property b of root property a", "a[1] selects the first
  element of the array in root property a".
- `retriable`: see [Idempotency](authentication-and-transport.md#idempotency).
- Envelopes by route: `paymentErrorResponse` (adds `paymentResult`) on every `CreatePayment` error,
  `refundErrorResponse` (adds deprecated `refundResult`) on refund `400`/`404`, `errorResponse` elsewhere.

## HTTP Statuses

**Published: 200, 201, 202, 400, 402, 403, 404, 409, 410, 500, 502, 503**, and "Make sure your application can handle
HTTP error codes not included in this list." `403` "Not authorized", `402` "Payment Rejected", `502` "We were unable to
process a message from a downstream partner/acquirer."

`409` has three published meanings:

| Meaning                                                                                              | Served by                                                                  |
|------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------|
| "the request is currently being processed" (idempotency)                                             | the idempotence key                                                        |
| "Either you submitted a duplicate request or you are trying to create something with a duplicate key" | nowhere: a completed repeat is a replay, and `merchantReference` has no uniqueness rule |
| "Cancellation is not allowed because payment is closed"                                              | the cancel route                                                           |

## Error Scenarios

With the published `errors.id` ("Fix errors.id") or code:

| Scenario                                  | Published                                                                                                   |
|-------------------------------------------|-------------------------------------------------------------------------------------------------------------|
| invalid API key or secret                 | `403`, `ACCESS_TO_MERCHANT_NOT_ALLOWED`                                                                     |
| unknown token                             | `UNKNOWN_TOKEN_ID`, with no status and no `errorCode` published. Simulator: `400` `UNKNOWN_TOKEN_ID` naming `cardPaymentMethodSpecificInput.token`, no `errorCode` and no `code`, although the schema requires `errorCode` on every `aPIError`. A client that reads `errorCode` without allowing for its absence fails on that response. Simulator decision ([Create Payment](payments.md#create-payment-with-stored-token)) |
| unknown payment id                        | `404`, `UNKNOWN_PAYMENT_ID`. Siblings `UNKNOWN_REFUND_ID`, `UNKNOWN_PAYOUT_ID`, `UNKNOWN_CAPTURE_ID`        |
| invalid currency or amount                | `INVALID_VALUE`. Bad amount example `errorCode` "50001111", `code` "1008", `propertyName` "order.amountOfMoney" |
| issuer decline                            | `402`, `paymentErrorResponse`. Codes `30921001`, `40001134` (3-D Secure failed), `40001137` (3-D Secure missing), `50001054` (brand/PAN mismatch) |
| capture rejected                          | `REJECTED_CAPTURE`, `93`, still capturable                                                                  |
| cancellation rejected                     | status `CANCELLATION_REJECTED`, `63`, not an error body                                                     |
| refund rejected                           | `83`, stays at `9`                                                                                          |
| refund before full capture                | `50001127`                                                                                                  |
| maintenance not allowed                   | `ACTION_NOT_ALLOWED_ON_TRANSACTION`                                                                         |
| payment method not enabled                | `PAYMENT_PRODUCT_NOT_AVAILABLE`                                                                             |
| operation limits                          | `50000429`, `50000430`                                                                                      |
| server errors                             | `500`, `502`, `503`                                                                                         |

## Simulator Decisions

| Case                                         | Answer                                                                                                                                                                       | Why                                                                                       |
|----------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------|
| `GET` of an unknown, expired or left hosted tokenization session | `404` with the unknown-payment `errorCode` and **no `errors.id`**                                                                                                            | no published unknown-object id fits the resource. Only Worldline's SDK prose names one, for Create Payment: "an unknown id gives `HOSTED_TOKENIZATION_SESSION_NOT_FOUND`", with no status, a published example at most |
| refused credential                           | `403` with `ACCESS_TO_MERCHANT_NOT_ALLOWED` and no `errorCode`, although the schema requires one on every `aPIError` (`WorldlineAnswers.refusedCredential`). A client that reads `errorCode` without allowing for its absence fails on that response | Worldline publishes no code for that id                                                   |
| an address no route answers                  | `404` `errorResponse` with neither `errors.id` nor `errors.errorCode`                                                                                                        | the published unknown-object ids (`UNKNOWN_PAYMENT_ID`, `UNKNOWN_REFUND_ID`, `UNKNOWN_PAYOUT_ID`, `UNKNOWN_CAPTURE_ID`, `UNKNOWN_TOKEN_ID`) each name an object a request sent. Worldline publishes no status for this case. Its troubleshooting page's example, "Technical error (non-existent/wrong API endpoint)", is "header content-lenght = 0", an empty body, while the schema states "We use JSON for all of our payloads, including error messages." |
| a method an address does not answer          | `405` `errorResponse`                                                                                                                                                        | `405` is absent from the published list, and the same page instructs a caller to handle statuses outside it |
| a failure nothing else answered              | bodyless `5xx`                                                                                                                                                               | no `errors.id` or `errorCode` is published for a failure of the platform itself |
| `ACTION_NOT_ALLOWED_ON_TRANSACTION`          | `400`, or `409` on a cancel of a payment not awaiting capture. No `errorCode` unless a scenario rule names one                                                               |                                                                                           |
| a repeat while the first request runs        | `409` with no `errors.id`, no `errorCode`, `retriable` `true`                                                                                                                | none published                                                                            |

Only `INVALID_VALUE` (`1008`) and `UNKNOWN_PAYMENT_ID` (`1002`) carry the deprecated `code`. No other answer does.
