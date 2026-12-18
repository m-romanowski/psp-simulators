# Grow Transport and Credentials

## Authentication and Transport

- Requests are server-to-server form data (rule). Every in-scope page says, verbatim: "All requests must be sent
  exclusively from your server's back end. Client-side (browser-based) requests are not supported and will be
  blocked." and "Do not include any special characters in any parameter of the API request." Grow defines no character
  set or error for the second rule, and the simulator does not enforce it.
- Base URL is configurable.
- `multipart/form-data` and `application/x-www-form-urlencoded` are read alike (decision, because Grow publishes only
  multipart). A body of any other type yields no fields. It is answered `707` on the endpoints that judge the amount first
  and `54` elsewhere, never a framework `415`.
- Credentials are read from the parsed body only, never from the query string.
- An empty form value counts as absent: `pageCode=` is answered `54` (probe). Callbacks are the opposite: an empty
  `err=` is present.
- Every answer of `/api/light/server/1.0`, success and failure alike, is HTTP 200 (example: every saved response of
  the Postman collection is `200 OK`). Success is body `status=1`. A failure has `status` other than `1` and an `err`
  object ([Response Envelope](#response-envelope)). The simulator also answers otherwise: an injected scenario fault,
  a held delay cut short (`503`/`504` `text/plain`,
  [A transport-fault 5xx is the gateway's](../../design-constraints/scenarios-and-faults.md#a-transport-fault-5xx-is-the-gateways)),
  an `updateMyUrl` url no callback has been addressed to (`422` `text/plain`,
  [Resend on Demand](callbacks.md#resend-on-demand-updatemyurl)), and a
  [request Grow never read](#requests-grow-never-read).
- Callbacks are unsigned: [Merchant Callback Contract](callbacks.md#merchant-callback-contract).
- Currency: Grow publishes no currency parameter and no currency error on any in-scope endpoint. ILS is the currency
  Grow assumes, as the platform page says: "The companyCommission value must be sent in ILS". `271` and `734` are
  denominated in shekels.

### Credentials per Endpoint

Credential fields are per endpoint, not uniform (rule, from each endpoint's body-parameter table):

| Endpoint                                                                                    | `userId`   | `pageCode` |
|---------------------------------------------------------------------------------------------|------------|------------|
| `createPaymentProcess`                                                                      | required   | required   |
| `createTransactionWithToken`, `settleSuspendedTransaction`                                  | required   | not a field |
| `refundTransaction`                                                                         | required   | optional   |
| `getTransactionInfo`, `getPaymentProcessInfo`, `approveTransaction`, `cancelBitTransaction` | not a field | required  |

- Rule and example disagree on `refundTransaction`: the Postman `Refund` request sends `pageCode` and no `userId`. The
  simulator accepts either, and answers `724` when a request carries neither.
- Rule and example disagree on `createPaymentProcess` too: the Postman *Delayed Payment* request sends `pageCode` and no
  `userId`. The simulator follows the rule and requires both.

Platform credentials (rule): "For platform partner integrations, each API request must include your unique `apiKey`"
(platform guidelines). The authentication page describes the credential as `APIKey`, `UserId` and `PageCode`. The only
in-scope schema that carries `apiKey` is `approveTransaction` under Payment Request, "Required only for companies that
are working with multiple businesses". `x-api-key` is a header on `CreatePaymentLink`, `UpdatePaymentLink` and
`SetAccountDetails` only, and all three are out of scope.

A Grow account of this simulator carries `userId` and `pageCode` and nothing besides (`GrowAccount.USER_ID`,
`GrowAccount.PAGE_CODE`), so `apiKey` is neither configurable nor read: a request that sends it on
`approveTransaction` is answered without it.

### Content Type and Hebrew Escaping

The response header is visible on the wire:

| Source                      | Says                                                                                                         |
|-----------------------------|--------------------------------------------------------------------------------------------------------------|
| Postman overview (rule)     | "All responses have a text/html content type and require parsing as application/x-www-form-urlencoded"      |
| Portal and Postman examples | JSON bodies. The saved `Cancel Bit Transaction` responses say `application/json`, and the saved callback says `application/x-www-form-urlencoded` |
| Probe, 10 endpoints         | `Content-Type: text/html, charset=UTF-8` over a JSON body                                                    |

Hebrew escaping (probe and example): every one of the ten live responses escaped every Hebrew character as `\uXXXX`,
e.g. `{"status":0,"err":{"id":716,"message":"\u05e4\u05e8\u05de\u05d8\u05e8 ..."},"data":""}`, while every published
example, portal and Postman alike, shows raw UTF-8. Same JSON value, different bytes.

| `wireForm`            | Reproduces       | Content type                 | Non-ASCII characters |
|-----------------------|------------------|------------------------------|----------------------|
| `LIVE_WIRE` (default) | the probe        | `text/html; charset=UTF-8`   | escaped as `\uXXXX`  |
| `PUBLISHED_EXAMPLE`   | the examples     | `application/json`           | raw UTF-8            |

The probe recorded the header with a comma, `text/html, charset=UTF-8`, and `GrowWireForm.LIVE_WIRE` sends a
semicolon. Whether the comma is Grow's own byte or a transcription slip is unverified, so a client that splits the
header on its separator reads one thing from Grow and another here.

## Invalid Credentials

- The Light API never returns HTTP 401 or 403. Every probed response was HTTP 200.
- `err.id` is always numeric. No string identifiers exist. The published corpus has 2- and 3-digit codes, and the
  probe added the 4-digit `1013`, so nothing may assume a width.
- Credential validation precedes business validation on some endpoints only. The lookups (`getTransactionInfo`,
  `getPaymentProcessInfo`, `approveTransaction`) answer a bad credential exactly like an unknown object.

The table is the probe and what the simulator emits. `54`, `180`, `701`, `716`, `724`, `730` and `801` are published
rows, and only their assignment to a credential failure is the probe's. `104`, `743` and `880` are in no published
table and rest on the probe alone. The endpoints marked decision were not probed.

| Endpoint                      | What was sent                       | Code   | Wire text                                     | Gloss                                                   | Evidence                          |
|-------------------------------|-------------------------------------|--------|-----------------------------------------------|---------------------------------------------------------|-----------------------------------|
| `createPaymentProcess`        | unknown `userId`/`pageCode`         | `701`  | `פרמטר קוד זיהוי אינו תקין userId`            | identification-code parameter invalid                   | probe (short text, as on token-server-response) |
| `settleSuspendedTransaction`  | unknown `userId`                    | `743`  | `אין עסק תואם ל userId שנשלח`                 | no business matching the `userId` sent                  | probe                             |
| `refundTransaction`           | `userId` sent, unknown              | `801`  | `קוד זיהוי עסק אינו תקין`                     | business identification code invalid                    | probe                             |
| `refundTransaction`           | `pageCode` only, unknown            | `716`  | `פרמטר קוד עסקה או תוקן אינו תקין`            | transaction code or token parameter invalid             | probe                             |
| `refundTransaction`           | neither                             | `724`  | `נדרש שדה userId או pageCode`                 | `userId` or `pageCode` required                         | probe                             |
| `getTransactionInfo`          | unknown `pageCode`                  | `716`  | `פרמטר קוד עסקה או תוקן אינו תקין`            | as above                                                | probe                             |
| `getPaymentProcessInfo`       | unknown `pageCode`                  | `716`  | `פרמטר קוד עסקה או תוקן אינו תקין`            | as above                                                | probe                             |
| `createTransactionWithToken`  | unknown `userId`                    | `880`  | `לא נמצא עסק מתאים לUserId`                   | no matching business for the `UserId`                   | probe                             |
| `createTransactionWithToken`  | no `transactionUniqueIdentifier`    | `104`  | `משתמש זה אינו קיים במערכת`                   | this user does not exist in the system                  | probe                             |
| `approveTransaction`          | unknown `pageCode`                  | `180`  | `פעולת עידכון לא בוצעה, רשומה לא נמצאה`       | update not performed, record not found                  | probe                             |
| `cancelBitTransaction`        | unknown `pageCode`                  | `730`  | `פרמטר קוד תהליך או תוקן אינו תקין`           | process code or token parameter invalid                 | probe                             |
| `getTokenTransactionsByExternalIdentifiers` | unknown `userId`      | `880`  | as `createTransactionWithToken`               |                                                         | decision (no probe)               |

- Missing credential field: `54`, text `חסרים נתונים:` followed by the field name, e.g. `חסרים נתונים:pageCode`
  (probe, and the wording on refund-overview-1). The error table's `חסרים שדות חובה : (parameter name)`, Postman's
  `חסרים שדות חובה : pageCode` (that template with the field filled in) and delayed-payment-response's
  `חסרים שדות חובה: pageCode` were never observed on the wire. A client must not match on the message.
- `54` is not the universal missing-field code. A settle without `sum` answered `707`, `הסכום אינו תקין`, the amount is
  not valid (probe).
- The amount is judged before the credential and before field presence. `createPaymentProcess` and
  `settleSuspendedTransaction` answer `707` for a missing, zero, negative or non-numeric amount even with an unknown
  `userId`. An empty form answers `707` (probe). The simulator applies the same order to `createTransactionWithToken`
  (decision).
- `1013`,
  `מזהה לא תקין. על המזהה להיות מספר שלם חיובי, ללא אפסים מובילים ושניתן לייצוג ב32 ביט (כלומר, קטן מ 4,294,967,295)`,
  the identifier is not valid: it must be a positive whole number with no leading zeros that fits in 32 bits.
  `createTransactionWithToken` returns it for a `transactionUniqueIdentifier` that is not a bare number. `4294967295`
  is accepted and `4294967296` refused, so the bound is inclusive, whatever the parenthesis says (probe).

## Response Envelope

Error body (example): `{"status": 0, "err": {"id": <n>, "message": "<Hebrew>"}, "data": ""}`. A failure never carries
identifiers in `data`. Success: `{"status": 1, "err": "", "data": {...}}`.

The JSON types vary between Grow's own examples, independently of the error class:

| Where                                    | `status`     | `err.id`      | Evidence       |
|------------------------------------------|--------------|---------------|----------------|
| API success                              | integer `1`  | none          | example        |
| `54`, Postman `createPaymentProcess`     | string `"0"` | string `"54"` | example        |
| `54`, delayed-payment-response           | integer `0`  | integer       | example        |
| `54`, refund-overview-1 and the live wire | string `"0"` | integer `54` | example, probe |
| `130`, `140`, `180`, `701`, `716`, `804` | integer `0`  | integer       | example        |

- `settleSuspendedTransaction` renders `statusCode`, `transactionId` and the card codes as strings, while
  `createTransactionWithToken` renders them as integers (example).
- Key order is observed and not part of any contract. On the wire, `54`, `180` and `724` put `err` first, and `104`,
  `701`, `716`, `730`, `743`, `801`, `880` and `1013` put `status` first (probe).
- The Postman `createPaymentProcess` success examples show a bare `data` object. The portal shows the full envelope,
  and the simulator emits the envelope.
- Callbacks are form data, so they have no JSON types.
- Simulator: integer `status` and `err.id` on every API response. `GrowModule` hands every endpoint
  `GrowScalarType.INTEGER`, and no setting selects the string form Grow's `54` examples show. A client that reads either
  field as a string will not match this wire.

### Transaction Record

The record every transaction endpoint returns, here as the `createTransactionWithToken` success (example, Postman and
token-transactions-response). Per-endpoint differences are noted at each endpoint:

```json
{
  "status": 1,
  "err": "",
  "data": {
    "asmachta": "89475113",
    "cardSuffix": "4580",
    "cardType": "Foreign",
    "cardTypeCode": 2,
    "cardBrand": "Visa",
    "cardBrandCode": 3,
    "cardExp": "0424",
    "firstPaymentSum": 0,
    "periodicalPaymentSum": 0,
    "status": "שולם",
    "statusCode": 2,
    "transactionTypeId": "1",
    "paymentType": "2",
    "sum": "1",
    "paymentsNum": 0,
    "allPaymentsNum": 1,
    "paymentDate": "28/11/22",
    "description": "test",
    "fullName": "test test",
    "payerPhone": "0505503144",
    "payerEmail": "no@mail.com",
    "transactionId": 236260,
    "transactionToken": "531bac1f99456a7140"
  }
}
```

Unpublished: whether `paymentType` in the response echoes the request or reflects the account.

## Requests Grow Never Read

Nothing is published for a request Grow never read: an address under `/api/light` that Grow does not serve, a method
one of its addresses does not answer, and a failure inside the gateway have no code and no status in the error table.
The one published status pattern, HTTP 200 on every saved answer of the API routes (example), means the operation ran.
The simulator never answers these in the Grow envelope. An unserved address and an unanswered method get this simulator's
`text/plain` diagnostic. A failure inside the gateway gets no body and no `Content-Type`
(`GrowWireFaults.THE_ANSWER`, [what a provider answers](../../design-constraints/unanswered-requests.md#what-a-provider-answers)).
