# Worldline Hosted Checkout

**Not served.** What Worldline publishes for the hosted checkout page, for a client that will meet it at the vendor.
Index: [README.md](README.md).

## Create Hosted Checkout

`POST /v2/{merchantId}/hostedcheckouts`

```json
{
  "order": {
    "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" },
    "references": { "merchantReference": "order-123" }
  },
  "feedbacks": { "webhooksUrls": ["https://merchant.example/worldline/webhooks"] },
  "hostedCheckoutSpecificInput": {
    "returnUrl": "https://merchant.example/worldline/return",
    "isRecurring": true,
    "cardPaymentMethodSpecificInput": { "tokenizationMode": "createWithConsent" }
  }
}
```

- `cardPaymentMethodSpecificInputBase.tokenize` is deprecated here in favour of
  `hostedCheckoutSpecificInput.cardPaymentMethodSpecificInput.tokenizationMode` (`createWithConsent`, `createAlways`,
  `useExplicitly`, `noTokenization`), and "This property is not allowed when cardpaymentmethodspecificinput.tokenize is
  specified."
- `isRecurring` belongs to `hostedCheckoutSpecificInput`: "Only payment products that support recurring payments will be
  shown. Any transactions created will also be tagged as being a first of a recurring sequence."
  `recurring.recurringPaymentSequenceIndicator` belongs to the server-to-server card input, not to hosted checkout.

Response (`createHostedCheckoutResponse`):

```json
{
  "RETURNMAC": "12345678-90ab-cdef-1234-567890abcdef",
  "hostedCheckoutId": "hc_123",
  "redirectUrl": "https://simulator.example/worldline/checkout/hc_123"
}
```

- `RETURNMAC`: "When the customer is returned to your site we will append this property and value to the query-string.
  You should store this data, so you can identify the returning customer."
- Lifetime three hours ("CreateHostedCheckout session is valid for three hours", "The redirectUrl is valid for three
  hours", "the hostedCheckoutId is valid for three hours"); `hostedCheckoutSpecificInput.sessionTimeout` default 180
  minutes, maximum 1440.
- On expiry at code `0` the payment moves to code `1` and a webhook is sent.

## Get Hosted Checkout Status

`GET /v2/{merchantId}/hostedcheckouts/{hostedCheckoutId}`

```json
{
  "status": "PAYMENT_CREATED",
  "createdPaymentOutput": {
    "paymentStatusCategory": "SUCCESSFUL",
    "payment": {
      "id": "3066019730_0",
      "status": "CAPTURED",
      "statusOutput": {
        "statusCategory": "COMPLETED",
        "statusCode": 9,
        "isCancellable": false,
        "isAuthorized": true,
        "isRefundable": true
      },
      "paymentOutput": {
        "cardPaymentMethodSpecificOutput": {
          "token": "token_123",
          "card": { "cardNumber": "************1111", "expiryDate": "1230" }
        }
      }
    }
  }
}
```

- `status` enum: `IN_PROGRESS`, `PAYMENT_CREATED`, `CANCELLED_BY_CONSUMER`.
- `paymentStatusCategory`: `SUCCESSFUL`, `REJECTED`, `STATUS_UNKNOWN`, distinct from `statusOutput.statusCategory` ("for
  API call GetHostedCheckoutStatus different values apply for this property").
- Takes a `hostedCheckoutId`, not a payment id; after three hours use `GetPayment` or `GetPaymentDetails`.
