# Grow Refunds

`refundTransaction`, which refunds a settled hold or a stored-card charge and creates a new transaction row. A void of a
hold is a settle followed by a same-day full refund ([Voiding a Suspended Transaction](holds.md#voiding-a-suspended-transaction)).
Evidence classes: [README](README.md#evidence-classes).

## Refund Transaction

`POST /api/light/server/1.0/refundTransaction`. Fields (rule): `transactionId`, `transactionToken`, `refundSum`,
`userId` (required on the page, absent from Postman), optional `pageCode`, and optional `stopDirectDebit=1` (ignored).
Which credential code a failure carries depends on what was sent
([Credentials per Endpoint](transport-and-credentials.md#credentials-per-endpoint)).

Rules (refund-overview):

- "Refund transactions can only be processed for transactions that have been previously charged". The simulator
  answers a refund of an unsettled hold with `813` (decision). The published wording of `813`,
  `לא ניתן לבצע חיוב לעסקה שלא בוצעה`, speaks of charging and not of refunding, and no Grow source assigns it to
  `refundTransaction`: the error table has no endpoint column, refund-overview and refund-transaction publish no code
  at all, and the only two published refund failure examples are `130` (Postman) and `210` (the response page).
- The page says both "It enables issuing full or partial refunds after a transaction" and "Refunds are applicable when
  you need to return the entire amount charged." The simulator allows partial refunds.
- The maximum is the refunded amount. An excess is `105` by default, with `190` or `218` by `refundExcessRejection`.
  `215` is an amount that is not usable at all.
- "Refunds are not possible if there is no balance in the account": `115`, with `merchantBalance=EMPTY`.
- Count: "A maximum of 2 refunds can be made through the API." / "For the third refund, please contact customer
  service." against `210`, which rejects the second refund. The default `refundAllowance` follows `210`, and
  `TWO_REFUNDS` follows the overview. "Through the API" may not mean per transaction.
- Same day: "If you want to refund money on the same day transaction has been made, that action won't be a refund but
  it will be a cancellation (i.e. in this situation you will not be able to refund a partial amount of the transaction,
  you can only cancel the whole transaction)". A same-day partial refund is `130`. A same-day full refund is allowed.
  `207` phrases the boundary as transmission rather than the calendar day. No example of a same-day full refund exists,
  so its status is unpublished, and every void takes that path.
- No invoice is generated.

| Check (simulator order)                                  | Code                                                      |
|----------------------------------------------------------|-----------------------------------------------------------|
| missing `transactionId`, `transactionToken`, `refundSum` | `54`                                                      |
| credential: `userId` sent / `pageCode` only / neither    | `801` / `716` / `724` (published rows, assignment probed) |
| unknown transaction or token                             | `716`                                                     |
| not settled                                              | `813` (decision)                                          |
| refund allowance used                                    | `210`                                                     |
| amount not positive or not numeric                       | `215`                                                     |
| above the refundable remainder                           | `105`, `190` or `218`                                     |
| same-day partial                                         | `130`                                                     |
| no merchant balance                                      | `115`                                                     |

A refund creates a new row (example):

- it has its own `transactionId` and a `refundedTransactionId` pointing at the original, and no `transactionToken` or
  `processId`, so `getTransactionInfo` cannot fetch it. Both published examples agree,
- the gap between ids differs: `235892` → `236256` in Postman and `425855` → `425856` on the response page, so no
  increment may be assumed. Grow does not say whether the two ids may be equal. The simulator never makes them equal,
- the response page's failure example is `210`, `בוצע זיכוי לעסקה זו, לא ניתן לזכות בשנית.`, and Postman's is `130`,
- `refundSum` is request-only. Whether the response `sum` is the refunded or the original amount is unpublished, and the
  simulator returns the refunded amount,
- the published body lacks `firstPaymentSum`, `periodicalPaymentSum`, `paymentsNum` and `allPaymentsNum` as well as the
  token and `processId`.

Success (example, Postman):

```json
{
  "status": 1,
  "err": "",
  "data": {
    "refundedTransactionId": 235892,
    "asmachta": "89474280",
    "cardSuffix": "4580",
    "cardType": "Foreign",
    "cardTypeCode": "2",
    "cardBrand": "Visa",
    "cardBrandCode": "3",
    "cardExp": "0523",
    "status": "תשלום שזוכה",
    "statusCode": 3,
    "transactionTypeId": "1",
    "paymentType": "2",
    "sum": "1",
    "paymentDate": "28/11/22",
    "description": "תיאור",
    "fullName": "לקוח לקוח",
    "payerPhone": "0505503144",
    "payerEmail": "nomail@nomail.com",
    "transactionId": "236256"
  }
}
```
