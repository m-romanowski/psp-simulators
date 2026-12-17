# Grow Lookups

The two reconciliation reads keyed by Grow's own id and token pairs. Both take `pageCode` and no `userId`, and answer
a bad credential exactly like an unknown object ([Invalid Credentials](transport-and-credentials.md#invalid-credentials)).
The retrace by the caller's own identifier is in
[token-charges.md](token-charges.md#retracing-a-token-payment-by-the-callers-own-identifier). Evidence classes:
[README](README.md#evidence-classes).

## Get Transaction Info

`POST /api/light/server/1.0/getTransactionInfo`. Fields: `pageCode`, `transactionId`, `transactionToken`. There is no
`userId`.

- The body is the [transaction record](token-charges.md#create-stored-card-transaction) plus `processId`,
  `processToken` and `customField`. In the examples, `statusCode`, `firstPaymentSum` and `paymentsNum` are integers,
  and `allPaymentsNum` is `"1"` in one example and `1` in the other.
- The portal example adds `directDebitId`, `paymentLinkProcessId`, `paymentLinkProcessToken` and `recurringDebitId`,
  which Postman omits. The simulator omits them.
- Every failure is `716`, which matches Grow's example for this endpoint.
- The correlation key is named `customField` here and in `getPaymentProcessInfo`, and `customFields` in callbacks. It
  renders as `{"cField1": "123456"}` when fields were sent and `[]` when none were (example). The simulator reproduces
  both.
- No example exists for a stored-card charge, so that shape is unwitnessed. The simulator returns `processId` and
  `processToken` as `""`.
- A refund row has no token, so it cannot be fetched here ([Refund Transaction](refunds.md#refund-transaction)). What a
  refunded original reports is undocumented.

## Get Payment Process Info

`POST /api/light/server/1.0/getPaymentProcessInfo`. Fields: `pageCode`, `processId`, `processToken`. There is no
`userId`.

- Every published failure example is `716`, while the error table assigns `730` to a process lookup. The default is
  `716`, and `processLookupRejection=PUBLISHED_TABLE` gives `730`. A process of another merchant is always `716`.
- An unpaid or abandoned process returns a zeroed row, not an empty array (example, Postman):

```json
{
  "status": 1,
  "err": "",
  "data": {
    "processId": "399507",
    "processToken": "7b5789f24568dff8e03c643",
    "customField": [],
    "transactions": [
      {
        "asmachta": "",
        "cardSuffix": "",
        "cardType": "",
        "cardTypeCode": "",
        "cardBrand": "",
        "cardBrandCode": "",
        "cardExp": "",
        "firstPaymentSum": "0",
        "periodicalPaymentSum": "0",
        "status": "לא שולם",
        "statusCode": "0",
        "transactionTypeId": "6",
        "paymentType": "0",
        "sum": "1",
        "paymentsNum": "0",
        "allPaymentsNum": "0",
        "paymentDate": "",
        "description": "תיאור",
        "fullName": "לקוח לקוח",
        "payerPhone": "0505503144",
        "payerEmail": "no@mail.co.il",
        "transactionId": "0",
        "transactionToken": ""
      }
    ]
  }
}
```

- `0` `לא שולם` is the one status where the enumeration and the examples agree. Empty strings are used, not absent
  keys, and the payer fields keep their values. The row maps to `NOT_INITIALIZED`.
- The example is a Bit process (`transactionTypeId` `6`). A declined card may produce the same row, and the simulator
  does not claim the row tells abandonment from decline.
