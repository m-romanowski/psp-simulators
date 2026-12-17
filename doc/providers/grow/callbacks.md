# Grow Merchant Callbacks

The server-to-server callback sent to `notifyUrl`, its acknowledgement through `approveTransaction`, the resend
schedule, and `updateMyUrl`. What triggers a callback is in
[The Hosted Page, and What Completing It Produces](hosted-payment.md#the-hosted-page-and-what-completing-it-produces).
Evidence classes: [README](README.md#evidence-classes).

## Merchant Callback Contract

Sent to `notifyUrl` as `application/x-www-form-urlencoded` (rule). Field sources: token-server-response,
delayed-payment-callback, the server-response-1 parameter table, and the one published wire body, which is Postman's
`NotifyURL Payload - Body Example`:

```text
err=&status=1&data%5Bstatus%5D=%D7%A2%D7%A1%D7%A7%D7%94%20%D7%9E%D7%95%D7%A9%D7%94%D7%99%D7%AA&data%5BstatusCode%5D=11&data%5BtransactionTypeId%5D=1&data%5BpaymentType%5D=2&data%5Bsum%5D=1.00&data%5BpaymentsNum%5D=1&data%5BallPaymentsNum%5D=1&data%5BpaymentDate%5D=26%2F8%2F21&data%5Bdescription%5D=&data%5BfullName%5D=%D7%90%D7%99%D7%99%D7%9C%20%D7%92%D7%A8%D7%A9%D7%95%D7%9F&data%5BpayerPhone%5D=0545283882&data%5BpayerEmail%5D=&data%5BcustomFields%5D%5BcField9%5D=a0d193523d15&data%5BtransactionId%5D=159955
```

### Authenticity and Correlation

- Grow callbacks are unsigned: no `P_SIGN`, HMAC or signature header in provider-compatible mode.
- Correlation relies on the private `notifyUrl`, the echoed `cField` values, the `processId`/`processToken` and
  `transactionId`/`transactionToken` pairs, and optionally `approveTransaction`.
- `cField1` is an opaque merchant token and is echoed exactly.
- No callback event vocabulary exists: the body has no event name, event id or attempt number. Every Grow event name in
  this simulator is its own, and an attempt override has nothing to act on.
- A test must not treat the redirect as the source of truth. A payer who never reaches the thank-you page does not
  affect the server-side outcome (rule, the-process).

### Encoding

As read off the wire body: brackets are `%5B`/`%5D` in keys, a space is `%20` and never `+`, `/` is `%2F`, and an
empty value is `key=` rather than an omitted pair. The simulator uses RFC 3986 percent-encoding for keys and values:
every octet outside `A-Za-z0-9-_.~` becomes an upper-case triplet. The body does not show `*`, which the simulator
encodes as `%2A`, or `~`, which it sends literally (decision). Pairs are joined by `&` with no leading `&`.

### Field Order and Evidence

Published wire order: `err`, `status`, `data[status]`, `data[statusCode]`, `data[transactionTypeId]`,
`data[paymentType]`, `data[sum]`, `data[paymentsNum]`, `data[allPaymentsNum]`, `data[paymentDate]`,
`data[description]`, `data[fullName]`, `data[payerPhone]`, `data[payerEmail]`, `data[customFields][cField9]`,
`data[transactionId]`, `data[transactionToken]`, `data[processId]`, `data[processToken]`.

Success order the simulator emits. Fields missing from the wire body are placed by the `approveTransaction` echo order.
The positions of `cardToken` and `payerBankAccountDetails` are invented:

`err`, `status`, `data[status]`, `data[statusCode]`, `data[sum]`, `data[firstPaymentSum]`, `data[periodicalPaymentSum]`,
`data[paymentsNum]`, `data[allPaymentsNum]`, `data[paymentDate]`, `data[asmachta]`, `data[description]`,
`data[fullName]`, `data[payerPhone]`, `data[payerEmail]`, `data[cardToken]` (only with `saveCardToken=1`),
`data[cardSuffix]`, `data[cardType]`, `data[cardTypeCode]`, `data[cardBrand]`, `data[cardBrandCode]`, `data[cardExp]`,
`data[payerBankAccountDetails][bankNum]`, `[branchNum]`, `[accountNum]`, `[accountName]` (all empty),
`data[customFields][cField1]` through `[cField9]` (those sent), `data[transactionId]`, `data[transactionToken]`,
`data[processId]`, `data[processToken]`.

| Field group                                                                                                       | Evidence                                                         |
|-------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `err`, `status`, `data[status]`, `[statusCode]`, `[sum]`, `[paymentsNum]`, `[allPaymentsNum]`, `[paymentDate]`, `[description]`, `[fullName]`, `[payerPhone]`, `[payerEmail]`, `[customFields][...]`, `[transactionId]`, `[transactionToken]`, `[processId]`, `[processToken]` | wire body                                          |
| `[asmachta]`, `[cardToken]`, the six card descriptors, `[firstPaymentSum]`, `[periodicalPaymentSum]`, `[payerBankAccountDetails][*]` | JSON renderings on the per-flow pages only             |
| `[transactionTypeId]`, `[paymentType]`                                                                            | in the wire body, and **not sent** by the simulator              |

- The SDK callback page renders `payerBankAccountDetails` as an object with four empty members, and the regular-payment
  page renders it as `""`.
- `err` is present and empty on success.
- Failure: `status=0`, `err[id]`, `err[message]`, `data=`. Grow's example is
  `{"status": 0, "err": {"id": 701, "message": "..."}, "data": ""}` (token-server-response). The simulator sends `701`
  with `פרמטר קוד זיהוי אינו תקין userId`.
- `customFields` is an empty array in Grow's J4/J5 example when no fields were sent.

### Code Tables

Rule, parameter-mapping. Unknown values pass through:

| Table               | Values                                                                                                |
|---------------------|-------------------------------------------------------------------------------------------------------|
| `cardTypeCode`      | `1` local, `2` foreign, `3` fuel, `5` gift/rechargeable. Every `approveTransaction` schema says `1-Local \| 2-Foreign \| 3-Fuel \| 4-Debit \| 5-Gift/Rechargeable` |
| `cardBrandCode`     | `2` Mastercard, `3` Visa, `5` Isracard, `7` Discover, `8` Diners                                       |
| `transactionTypeId` | `1` credit card, `5` Paybox, `6` Bit, `13` Apple Pay, `14` Google Pay, `15` bank transfer              |

### Flow Discrimination

- `statusCode` `11` is returned for both the hold and the token-only callback, so it cannot tell them apart.
- `data[cardToken]` cannot tell them apart either, because this contract sends `saveCardToken=1` on both.
- The discriminator is `data[customFields][cField2]` (decision): absent means a token was saved and no funds are held,
  and present means a hold is ready for capture. A merchant that sends no `cField2` has no discriminator.
- `statusCode` `2` in a callback belongs to `chargeType=1`, which is out of scope. It is published for Bit on the SDK
  and regular-payment pages (`transactionTypeId` `6`), and for card (`1`) on payment-request-callback and
  recurring-payment-callback.

Callback outcomes: success without `cField2` saves a token, success with `cField2` marks the hold ready for capture, and
failure marks the process failed. Negative scenarios: wrong `cField1`, token mismatch, unknown process or transaction,
duplicate callback, delayed callback, and a missing `approveTransaction`.

## Approve Transaction Callback

`POST /api/light/server/1.0/approveTransaction`. The only credential is `pageCode`. The other fields (rule and Postman)
are `transactionId` and `transactionToken` plus the echoed notification fields `transactionTypeId`, `paymentType`, `sum`,
`firstPaymentSum`, `periodicalPaymentSum`, `paymentsNum`, `allPaymentsNum`, `paymentDate`, `asmachta`, `description`,
`fullName`, `payerPhone`, `payerEmail`, `cardSuffix`, `cardType`, `cardTypeCode`, `cardBrand`, `cardBrandCode`,
`cardExp`, `processId` and `processToken`. The simulator reads nothing from the echoed fields.

- Success is `{"status": 1, "err": "", "data": ""}` (example). `Cancel Bit Transaction` has the same body, so an empty
  `data` does not identify this endpoint.
- Failure: `180`, `פעולת עידכון לא בוצעה, רשומה לא נמצאה` (example). The simulator uses it for an unknown credential, a
  missing id or token, and an unknown transaction. A missing `pageCode` is `54`. A repeated approval succeeds again.
- "This step does not alter the transaction status nor does it cancel or approve it" and "The transaction will be
  processed even if the ApproveTransaction request is not executed or fails" (rule, server-to-server-callback).

### Whether the Call Is Required

**Undecidable from the published sources.** The simulator exposes the endpoint, and a payment completes without it.

| Source                                           | Says                                                                                                                  |
|--------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------|
| approve-transaction, Important Notes, 2nd bullet | "It is a critical component of the overall process and must be performed for every successful transaction."         |
| approve-transaction, Important Notes, 3rd bullet | "Do not send this request in the case of token transactions (created with createTransactionWithToken) or delayed transactions (J4J5), or for save token only scenarios." |
| server-response, server-to-server-callback       | "Upon receiving the update, you are required to execute the ApproveTransaction API call"                              |
| the-process                                      | "Upon receiving this notification, you must call the “approveTransaction” method to approve the transaction"          |
| Postman                                          | "It is not required to approve a token transaction." and "It is not required to approve a delayed transaction."       |
| Portal navigation                                | regular-payment, payment-request and recurring-payment each have an Approve page, and J4/J5 and token do not          |

### Acknowledgement and Resend

Grow defines acknowledgement in two ways:

- server-response-1: "it is imperative that you send a response to Grow's server, confirming the receipt of our call. In
  the event that no response is received, our server will make additional attempts". The same page says separately to
  call ApproveTransaction,
- approve-transaction: "When Grow consistently does not receive these acknowledgments, Grow will resend the server
  update up to 5 additional times", followed by "If acknowledgments are still not received, Grow may contact the
  business to confirm that everything is working properly".

Callback delivery can be configured to wait for approval: `callbackAcknowledgement=HTTP_2XX` (default) counts a 2xx
reply, and `APPROVE_TRANSACTION` waits for the call. A missing approval stays visible in callback audit and can be
retried by control. The setting name `callbackAcknowledgement` is invented: waiting for approval is a property of the
merchant's Grow account, and Grow publishes no name for it.

| Source                     | Attempts                       | Delays                                                                                                   |
|----------------------------|--------------------------------|----------------------------------------------------------------------------------------------------------|
| approve-transaction (rule) | 1 + "up to 5 additional times" | none published                                                                                           |
| server-response-1 (rule)   | 6                              | "Grow retries the update at 10, 20, and 30-minute intervals", "1-3 times after 10 minutes.", "4-5 times after 20 minutes.", "6 times after 30 minutes.", with "the initial call occurs immediately after the transaction, followed by subsequent calls at 10-minute intervals" |
| simulator (decision)       | 6                              | `PT0S, PT1S, PT5S, PT30S, PT2M, PT5M` (`webhook.retryPlan`), replaceable per test run through `settings`, and a queued delivery keeps its plan |

## Resend on Demand (updateMyUrl)

Rule, on the per-flow callback pages, server-response-1, token-server-response and Postman:
`GET https://sandbox.meshulam.co.il/api/light/server/1.0/updateMyUrl/?url=MySiteURL`, "This GET request simulates the
callback notification by sending an HTTP request to the URL you specify." Grow publishes no body and no response. The
simulator's behaviour is a decision:

- it re-sends the newest callback already addressed to `url`, through the normal delivery queue and audit, and answers
  `{"status": 1, "err": "", "data": ""}`,
- a url no callback has been addressed to is refused with a diagnostic rather than a Grow envelope,
- no credential is read, and `url` comes from the query string,
- a missing or empty `url` is answered `54`.
