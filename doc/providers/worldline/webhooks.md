# Worldline Webhooks

**Not served**, including the webhook test routes. What Direct publishes about webhook delivery, and what only
Worldline's SDKs or Connect name. Index: [README.md](README.md).

## Delivery

- `POST` to the merchant URL: "A webhook is a POST request from our platform to an HTTPS endpoint at your server."
  `Content-Type: application/json`.
- Signature: "Validate the signature on the message." (published rule); the Java SDK says the request "should contain
  the two headers for the keyId and the signature". **Direct names neither header**
  ([Webhook Headers Named Only in Worldline's SDKs](#webhook-headers-named-only-in-worldlines-sdks)).
- Retries ("Failure Recovery"): five, at 10 minutes, 1 hour, 2 hours, 8 hours, 24 hours, "relative to last delivery
  attempt"; header `retry-count`, `0` on the first attempt.
- Any non-2xx fails; "Decouple your business logic from the actual handling of the webhook message. We strongly
  recommend answering right away with a 2xx status code before you perform any follow-up actions later on."
- **No endpoint-verification handshake.** Direct uses `validateCredentials` and `sendtest` instead: "use our dedicated
  ValidateWebhookCredentials / SendTestWebhooks endpoints."
- Webhooks are asynchronous and "not suitable for handling real-time events for the checkout process".

Connect, not Direct: `X-GCS-Signature` and `X-GCS-KeyId` on its webhooks page, a GET challenge with
`X-GCS-Webhooks-Endpoint-Verification`, ten retries over 48 hours, and a 5-minute pause after five consecutive failures.

## Webhook Headers Named Only in Worldline's SDKs

- **`X-GCS-Signature` and `X-GCS-KeyId` are Direct's webhook headers, undocumented.** Both are hard-coded in the Direct
  Java and PHP server SDKs; the signature is Base64 HMAC-SHA256 over the raw body, compared in constant time. Neither
  string occurs on any of the 198 pages the Direct sitemap lists, and `GCS` does not occur in the contract document.
- Other `X-GCS-` headers (idempotence key, its response timestamp, the date header) are documented on Direct.
- Sources that say the Direct guide documents these headers conflate Direct with Connect.

## Configuration

- up to five account URLs ("You can add up to five URLs by repeating the operation."),
- request-level `feedbacks.webhooksUrls[]` (`maxItems: 5`, each `maxLength: 325`); `feedbacks.webhookUrl` is deprecated,
- request-level URLs **replace** account URLs: "sending any value in property feedbacks.webhooksUrls will overwrite the
  values you have configured in your account"; "URLs defined on transaction level ... will override URLs in both
  PSPID/group level", and "API credentials defined on PSPID level will override credentials on group level",
- a webhook needs "At least on endpoint URL" and "At least a valid API key/secret pair on either PSPID/group level".

## Envelope and Events

A **bare JSON array** (published example, "Messages"):

```json
[
  {
    "apiVersion": "v1",
    "id": "34b8a607-1fce-4003-b3ae-a4d29e92b232",
    "created": "2020-12-09T11:20:40.3744722+01:00",
    "merchantId": "merchant-1",
    "payment": {
      "paymentOutput": {
        "amountOfMoney": { "amount": 1000, "currencyCode": "EUR" },
        "paymentMethod": "card"
      },
      "status": "CREATED",
      "statusOutput": {
        "isCancellable": false,
        "statusCategory": "CREATED",
        "statusCode": 0,
        "isAuthorized": false,
        "isRefundable": false
      },
      "id": "3066019730_0"
    },
    "type": "payment.created"
  }
]
```

- No `events` key is published.
- Contradiction: the `payment.test` sample under "Testing" is a bare object with `"apiFullVersion": "v1.1"`, not an
  array.
- Contradiction: `payment.created` pairs with `CREATED` / `0` in "Messages" and with `5` in "Status Changes"
  ([vendor walkthrough](maintenance-operations.md#payment-identifiers-and-the-operation-list)).

| Event                              | Published                                                                                                  |
|------------------------------------|------------------------------------------------------------------------------------------------------------|
| `payment.created`                  | "The transaction or the operation (i.e. a refund ) has been created. This is the initial state once a new payment is created." |
| `payment.redirected`               | "The consumer has been redirected to a 3rd party to complete the authentication/payment." |
| `payment.authorization_requested`  | "We have requested an authorization against an asynchronous system and is awaiting its response." |
| `payment.pending_approval`         | "There are transactions waiting for your approval." |
| `payment.pending_completion`       | "There are transactions waiting for you to complete them." |
| `payment.pending_capture`          | "There are transactions waiting for you to capture them." |
| `payment.capture_requested`        | `91`; "The transaction is in the queue to be captured. (For cards, this means that the transaction has been authorised.)" |
| `payment.captured`                 | `9`                                                                                                        |
| `payment.rejected`                 |                                                                                                            |
| `payment.rejected_capture`         | `93`                                                                                                       |
| `payment.cancelled`                | published twice: "Applicable only for transactions reaching statusOutput.statusCode=6." and "Applicable only for transactions reaching statusOutput.statusCode=1 ." (consumer cancel or session expiry) |
| `payment.refunded`                 | `8`                                                                                                        |
| `refund.refund_requested`          | `81`                                                                                                       |
| `payment.test`                     | only in "Testing"                                                                                          |
| `paymentlink.*`                    | `created`, `clicked`, `paid`, `cancelled`, `expired`, `payment.rejected`, `payment.cancelled`; out of scope |

- Online events (merchant-caused) mint a new payment id; offline events do not.
- Duplicates share `payment.id` and `type`, not the event `id`: "Duplicate webhooks will have identical values for both
  properties payment.id and type ." Duplicates are normal.

## Validate Webhook Credentials and Send Test Webhook

| Route                                              | Body                                                                              | Answers                                                                                                            |
|----------------------------------------------------|-----------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------|
| `POST /v2/{merchantId}/webhooks/validateCredentials` | `{"key": "bfa99cffb98dcad6c7f15824f5eb37", "secret": "0mw3LBod/3yPuI+UOmjpVmzL8U+YaTDC44haC6bzQpw="}` | `200` `validateCredentialsResponse`, `403` "API authentication failed."                                            |
| `POST /v2/{merchantId}/webhooks/sendtest`          | `{"url": "https://your-webhooks-url.com"}`                                        | `204`, or `400`, `403`, `404` "Configuration for sending webhook messages was not found."                          |

`secret` is a proof: "The base64-encoded value of an empty string hashed over by the webhooks secret ... Use exclusively
hashing algorithm HMAC 256". An omitted `url` uses the account's configured URL.
