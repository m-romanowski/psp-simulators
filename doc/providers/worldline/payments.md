# Worldline Payments

Creating a payment from a stored token, and the published branches the simulator does not serve: 3-D Secure, wallets
and approval. Index: [README.md](README.md). What follows a created payment:
[maintenance-operations.md](maintenance-operations.md).

## Create Payment With Stored Token

`POST /v2/{merchantId}/payments` answers **`201`** ("a payment object was created") with a `Location` header ("The URI of
this created resource is returned in the Location header").

### Authorization Modes

Published schema `authorizationMode`, published rule "Process requests":

| Mode                  | Published                                                                                                                                         | Partial capture | Partial cancel |
|-----------------------|---------------------------------------------------------------------------------------------------------------------------------------------------|-----------------|----------------|
| `PRE_AUTHORIZATION`   | "Only blocks the order.amountOfMoney.amount up to 30 days. You can cancel the authorisation any time, both fully and partially. Supports both full and partial captures." | yes | yes |
| `FINAL_AUTHORIZATION` | "Only blocks the order.amountOfMoney.amount for 7 days. You can cancel the authorisation any time, but only fully. Supports only full captures." | no              | no             |
| `SALE`                | "Blocks and captures the order.amountOfMoney.amount in one go."                                                                                   | —               | —              |
| unspecified           | "In case the acquirer does not allow this to be specified the authorizationMode is 'unspecified', which behaves similar to a final authorization." | no            | no             |

Simulator: an omitted `authorizationMode` is `FINAL_AUTHORIZATION` (inference from the last row). Cancel in the
simulator: [Cancel Payment](maintenance-operations.md#cancel-payment).

### Request

```json
{
  "order": {
    "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" },
    "customer": { "merchantCustomerId": "customer-123" },
    "references": { "merchantReference": "order-123" }
  },
  "feedbacks": { "webhooksUrls": ["https://merchant.example/worldline/webhooks"] },
  "cardPaymentMethodSpecificInput": {
    "token": "token_123",
    "isRecurring": true,
    "authorizationMode": "SALE"
  }
}
```

Minimum pre-authorization body:

```json
{
  "order": {
    "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" },
    "references": { "merchantReference": "order-123" }
  },
  "feedbacks": { "webhooksUrls": ["https://merchant.example/worldline/webhooks"] },
  "cardPaymentMethodSpecificInput": {
    "token": "token_123",
    "authorizationMode": "PRE_AUTHORIZATION"
  }
}
```

- Instead of the token, a root-level `hostedTokenizationId` may be sent: "Use this field after a successful Hosted
  Tokenization session to create a payment with the tokenized payment method details." Simulator: one of the two is
  required, both is refused. An unknown `hostedTokenizationId`, or one no payer has finished, is `400` `INVALID_VALUE`
  naming `hostedTokenizationId` (simulator decision: no published unknown-object `errors.id` fits a session). Only
  Worldline's SDK prose names one, "an unknown id gives `HOSTED_TOKENIZATION_SESSION_NOT_FOUND`", with no status: a
  published example at most.
- Unknown `token`: Worldline publishes `errors.id` `UNKNOWN_TOKEN_ID` (published rule, "Fix errors.id": "You have sent
  a CreatePayment/CreateHostedCheckout request for a Card On File payment with an invalid/non-existent token"), and no
  HTTP status, `code` or `errorCode` for it. Simulator: `400` `UNKNOWN_TOKEN_ID` naming
  `cardPaymentMethodSpecificInput.token`, with no `errorCode` and no `code`, although the schema requires `errorCode` on
  every `aPIError`. A client that reads `errorCode` without allowing for its absence fails on that response (simulator
  decision: no status and no code are published for this id).
- `amount` is minor units, `0` to `999999999999`. `amount` and `currencyCode` required. `currencyCode` three characters.
  `merchantReference` `maxLength: 40`.
- NUL handling (simulator decision: no rule for that value is published):

  | Field holding a NUL                         | Answer                                          |
  |---------------------------------------------|-------------------------------------------------|
  | `merchantReference` or `merchantCustomerId` | `400` `INVALID_VALUE` naming that property      |
  | `currencyCode`                              | `400` `INVALID_VALUE` naming `order.amountOfMoney` |
  | `token` or `hostedTokenizationId`           | treated as naming no stored object: answered as an unknown token or session |

### Response

Published schema, `createPaymentResponse`:

```json
{
  "creationOutput": {},
  "payment": {
    "id": "3066019730_0",
    "status": "PENDING_CAPTURE",
    "statusOutput": {
      "statusCategory": "PENDING_MERCHANT",
      "statusCode": 5,
      "isCancellable": true,
      "isAuthorized": true,
      "isRefundable": false
    },
    "paymentOutput": {
      "amountOfMoney": { "amount": 5000, "currencyCode": "PLN" },
      "paymentMethod": "card",
      "cardPaymentMethodSpecificOutput": {
        "card": { "cardNumber": "************1111", "expiryDate": "1230" },
        "token": "token_123"
      }
    }
  }
}
```

- A pre-authorization succeeds at `PENDING_CAPTURE` / `PENDING_MERCHANT` / `5` (published rule, "Authorisation mode").
- Simulator: a `SALE` answers `201` at `CAPTURED` / `COMPLETED` / `9`, and its operation list holds an authorization
  and a capture. That is the statuses page's triple for `9`. The "Authorisation mode" row "Direct sale" publishes
  `PENDING_CAPTURE` / `PENDING_MERCHANT` / `9` ([both](statuses.md#where-worldlines-publications-disagree)).
- Every declared error of this operation is `paymentErrorResponse` (`errorId`, `errors[]`, `paymentResult`). A decline is
  `402` "Payment Rejected" ([errors.md](errors.md)).
- Simulator: a declined payment is stored at `REJECTED` / `UNSUCCESSFUL` / `2` and returned as `paymentResult`. Its
  `errors[]` item carries `PAYMENT_PLATFORM_ERROR`, the scenario rule's `errorCode` and no `errors.id`.

### Wallets

**Not served.** `mobilePaymentMethodSpecificInput` with `paymentProductId`, `encryptedPaymentData` or
`decryptedPaymentData`, `authorizationMode`, `requiresApproval`. Google Pay samples use `"paymentProductId":"320"`,
`"requiresApproval":true`, and put `tokenize` and `recurring` under `paymentProduct320SpecificInput`.

## Three-D Secure and merchantAction

**Not served.**

- `createPaymentResponse.merchantAction.actionType` has six values. `REDIRECT` means "The customer needs to be
  redirected using the details found in redirectData".
- Server-to-server branches: frictionless (`actionType=null`), challenge (`REDIRECT`, redirect to
  `merchantAction.redirectData.redirectURL`, return via `cardPaymentMethodSpecificInput.returnUrl`), no 3-D Secure
  (`null`).
- The challenge pairs with `REDIRECTED` / `46` "Waiting authentication", where an abandoned check stays "indefinitely".
- The statuses page writes `MerchantAction.ActionType`. The schema spelling governs.

## Approval Has No Endpoint

**Not served.** `requiresApproval` (on `redirectPaymentMethodSpecificInput` and `mobilePaymentMethodSpecificInput`):
"true = the payment requires approval before the funds will be captured using the Approve payment or Capture payment
API". No `approve` path exists in the schema. The authorisation-mode page calls it "Applicable to non-card payments
(i.e. Paypal)", while Google Pay samples set it on the mobile input. Reading taken (inference): `CapturePayment` is the
only way forward.
