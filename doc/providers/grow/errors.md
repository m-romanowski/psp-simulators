# Grow Errors and Declines

Envelope: [Response Envelope](transport-and-credentials.md#response-envelope). Credential failures per endpoint:
[Invalid Credentials](transport-and-credentials.md#invalid-credentials).

## Error Scenarios

Source: https://developers.grow.business/reference/errors unless marked. "There might be more", so the table is not
exhaustive. A scenario may emit any code of 2 to 4 digits with no leading zero (`GrowErrors.ERROR_ID_PATTERN`), with an empty
`err.message` whatever this table records; a [decline](#declines) named by its scenario code carries its published text
(`GrowErrors.chosenByScenario`).

| Code   | Wire text                                                                                           | Gloss                                                           | Emitted by the simulator                                        |
|--------|-----------------------------------------------------------------------------------------------------|-----------------------------------------------------------------|-----------------------------------------------------------------|
| `54`   | table: `חסרים שדות חובה : (parameter name)`. Wire: `חסרים נתונים:<field>`                           | missing required fields                                         | missing field, every endpoint, with the wire text               |
| `104`  | `משתמש זה אינו קיים במערכת` (probe, not in table)                                                  | user does not exist                                             | token charge and retrace, no `transactionUniqueIdentifier`      |
| `105`  | `לא ניתן לבצע זיכוי על סכום הגדול מהסכום המקורי`                                                   | refund above the original                                       | refund excess (default)                                         |
| `115`  | `אין אשראי מספק לביצוע הזיכוי. אנא פנה לשירות הלקוחות בטלפון 3144*.`                               | no balance for the refund, call customer service                | `merchantBalance=EMPTY`                                         |
| `130`  | `לא ניתן לבצע זיכוי חלקי על עסקה שבוצעה היום`                                                      | partial refund of a same-day transaction                        | refund                                                          |
| `140`  | `לא ניתן לבצע תשלום עם טוקן, קוד מזהה טוקן אינו תקין` (example, not in table)                     | invalid token                                                   | token charge, retrace                                           |
| `170`  | `עסקה לא קיימת`                                                                                     | transaction does not exist                                      | no                                                              |
| `180`  | `פעולת עידכון לא בוצעה, רשומה לא נמצאה`                                                             | record not found                                                | `approveTransaction`                                            |
| `190`  | `לא ניתן לבצע זיכוי, סכום הזיכוי גדול מסכום החיוב`                                                 | refund above the charge                                         | `refundExcessRejection=CHARGE_AMOUNT`                           |
| `207`  | `לא ניתן לבצע זיכוי חלקי כי העסקה עדיין לא שודרה`                                                  | partial refund before transmission                              | no                                                              |
| `210`  | `בוצע זיכוי לעסקה זו, לא ניתן לזכות בשנית.`                                                        | already refunded                                                | refund allowance used                                           |
| `215`  | `הסכום לזיכוי אינו תקין`                                                                           | refund amount not valid                                         | refund                                                          |
| `218`  | `סכום הזיכוי גדול מסכום העסקה`                                                                     | refund above the transaction                                    | `refundExcessRejection=TRANSACTION_AMOUNT`                      |
| `300`  | `בעל עסק זה אינו מורשה לשירות API`                                                                 | business not authorised for the API                             | no                                                              |
| `701`  | table: `פרמטר קוד זיהוי אינו תקין: userId / pageCode`. Wire: `פרמטר קוד זיהוי אינו תקין userId`     | identification code invalid                                     | `createPaymentProcess` and the failure callback, with the wire text |
| `707`  | `הסכום אינו תקין`                                                                                  | amount not valid                                                | amount on create, settle, token charge                          |
| `712`  | `העסקה כבר בוצעה`                                                                                   | already carried out                                             | duplicate unique or group identifier (decision)                 |
| `714`  | `הגישה נחסמה`                                                                                       | access blocked                                                  | no                                                              |
| `715`  | `אין הרשאה לעסק לצפות בעסקה זו`                                                                    | not authorised to view this transaction                         | no                                                              |
| `716`  | `פרמטר קוד עסקה או תוקן אינו תקין`                                                                 | transaction code or token invalid                               | lookups, refund                                                 |
| `722`  | `לא ניתן לבצע אישור לעסקה שלא בוצעה או בוטלה`                                                      | cannot approve a transaction not done or cancelled              | no                                                              |
| `723`  | `apiKey שדה חובה`                                                                                   | `apiKey` required                                               | no                                                              |
| `724`  | table: `אירעה שגיאה בטעינת נתונים אנא חזור לבחירת אמצעי תשלום מחדש נדרש שדה userId או pageCode`. Wire: `נדרש שדה userId או pageCode` | data-loading error, `userId` or `pageCode` required | refund with neither credential, wire text      |
| `730`  | `פרמטר קוד תהליך או תוקן אינו תקין`                                                                 | process code or token invalid. In no example, returned live     | `cancelBitTransaction`, and process lookup by setting           |
| `731`  | `קוד pageCode אינו תואם את קוד ה-pageCode שאיתו בוצעה הזיהוי`                                       | `pageCode` does not match the identifying one                   | no                                                              |
| `736`  | `לא ניתן לשלוח את הפרמטרים paymentNum ו-maxPaymentNum באותה קריאה`                                  | both instalment fields                                          | `createPaymentProcess`                                          |
| `740`  | `החשבון מוגדר עם סוג תשלום רגיל בלבד, לא ניתן לשלוח פרמטר maxPaymentNum או paymentNum.`             | regular-payments-only account                                   | no                                                              |
| `743`  | `אין עסק תואם ל userId שנשלח` (probe, not in table)                                                | no business for the `userId`                                    | settle                                                          |
| `801`  | `קוד זיהוי עסק אינו תקין`                                                                           | business identification code invalid                            | refund with an unknown `userId`                                 |
| `802`  | `קוד עסקה או טוקן אינו תקין`                                                                        | near-twin of `716`. Assigned to no endpoint, and every probe of an unknown transaction answered `716` | no            |
| `803`  | `J5 פג תוקף`                                                                                        | J5 expired                                                      | settle past a deadline                                          |
| `804`  | `לא ניתן לשחרר עסקה בסכום הגבוה מתפיסת המסגרת`                                                     | above the frame capture                                         | settle ceiling (default)                                        |
| `808`  | `לא ניתן לבצע שחרור לעסקה ששוחררה`                                                                 | already released                                                | settle                                                          |
| `809`  | `שחרור התשלום נכשל`                                                                                 | release failed, no published trigger                            | no                                                              |
| `810`  | `לא ניתן לבצע שחרור לסוג עסקה זה`                                                                  | type cannot be released                                         | settle of a non-hold                                            |
| `812`  | `קוד זיהוי חברה אינו תקין (apiKey)`                                                                 | company code (`apiKey`) invalid                                 | no                                                              |
| `813`  | `לא ניתן לבצע חיוב לעסקה שלא בוצעה`                                                                | charge of a transaction not carried out                         | settle of an unknown transaction, refund of an unsettled one (decision) |
| `814`  | `הסכום המירבי לביצוע החיוב הוא עד 30% יותר מסכום העסקה.`                                            | at most 30% above                                               | `settlementCeiling=THIRTY_PERCENT_ABOVE`                        |
| `819`  | `אין באפשרותך לבצע תשלום כעת  \נסה בשלב יותר מאוחר` (example, not in table)                        | cannot pay now, try later                                       | by scenario, with an empty message ([Settle Suspended Transaction](holds.md#settle-suspended-transaction)) |
| `880`  | `לא נמצא עסק מתאים לUserId` (probe, not in table)                                                  | no business for the `UserId`                                    | token charge, retrace                                           |
| `890`  | `לא ניתן לשלם בסכום הנמוך מ- 0`                                                                     | amount below 0                                                  | no. The probe answered `707` for a negative or zero amount      |
| `1013` | see [Invalid Credentials](transport-and-credentials.md#invalid-credentials) (probe, not in table)   | identifier not a 32-bit whole number                            | token charge, retrace                                           |
| `103`, `451`, `452`, `453` | see [Declines](#declines) (token page, not in this table)                               | token-charge declines                                           | by scenario                                                     |
| `440`  | no text recorded (probe)                                                                            | transaction not found                                           | no                                                              |
| `403`  | `Forbidden - לא נשלח X-API-KEY`                                                                     | a table row that is also an HTTP status. It belongs to the `x-api-key` endpoints | no                               |

Required scenarios with no published code, and how the simulator answers them:

| Scenario                                                   | Simulator                                               |
|------------------------------------------------------------|---------------------------------------------------------|
| duplicate `transactionUniqueIdentifier`                    | `712` (decision)                                        |
| duplicate `transactionGroupIdentifier`                     | `712` (decision)                                        |
| full refund of an unsettled hold                           | `813` (decision)                                        |
| zero or negative amount                                    | `707` (published row; the probe answered it, not `890`) |
| unsupported currency                                       | none: Grow has no currency parameter                    |
| transient HTTP or network error, malformed `data` or `err` | scenario faults                                         |

## Declines

An API decline is the envelope failure: `status: 0`, a numeric `err.id`, `data: ""`, and no status pair.

Token-charge decline reasons (rule and example, token page, "Optional Error Details:",
`פירוט שגיאות אופציונליות לחיוב טוקן לא תקין`). The simulator emits each by the scenario code shown:

| `err.message`                                                           | `err.id` | Class (`סופי` final)  | Gloss                                           | Scenario code                   |
|-------------------------------------------------------------------------|----------|-----------------------|-------------------------------------------------|---------------------------------|
| `כרטיס פג תוקף.`                                                        | `103`    | `סופי`                | expired card                                    | `expiredCard`                   |
| `כרטיס גנוב - עסקה לא מאושרת`                                           | `103`    | `סופי`                | stolen card, not approved                       | `stolenCard`                    |
| `כרטיס חסום - עסקה לא מאושרת`                                           | `103`    | `סופי`                | blocked card, not approved                      | `blockedCard`                   |
| `חברת האשראי לא אשרה את העסקה`                                          | `103`    | `לא סופי`             | the credit company did not approve              | `creditCompanyDidNotApprove`    |
| `כרטיס האשראי אינו פעיל/פג תוקף, נא לפנות ללקוח לקבלת כרטיס חדש`        | `451`    | `סופי`                | card inactive or expired, ask for a new card    | `cardInactiveOrExpired`         |
| `חברת האשראי חסמה את הכרטיס, נא לפנות ללקוח לבדיקה`                     | `452`    | `סופי`                | the credit company blocked the card             | `cardBlockedByTheCreditCompany` |
| `חסימת מערכת`                                                           | `453`    | `סופי`                | system block                                    | `systemBlock`                   |

Published body: `{"err": {"id": 103, "message": "כרטיס גנוב - עסקה לא מאושרת"}, "status": 0, "data": ""}`. The rule: "If a
tokenized charge encounters a final error (e.g., card expired, stolen card), cease charging the token, delete it, and
update the customer's new card number." `103`, `451`, `452` and `453` appear in no error table. Under `103` the reason is
in the message, not the code.

- Nothing equivalent is published for a hosted-page decline, and no endpoint has an issuer-code field. Postman's
  "Failure of payments notification will be recieved without the reason of failure" is published under Bit, Google Pay
  and Apple Pay only.
- Enumerated status `9`, "Transaction denied", appears in no example, and nothing here writes it
  ([Native Status Codes](status-mapping.md#native-status-codes)). A client that switches on `9` for a denial reads the
  failure envelope and a numeric `err.id` instead.
- No card number produces a decline. The testing-environment page lists `4580458045804580`, `4580000000000000` and
  `4580111111111121`. The first is "suitable for testing failed transactions in multiple payments". Declines come from
  scenario configuration. The presets `preauth-success-capture-decline` and `card-add-failed` are driven by a
  `TERMINAL_FAILURE` rule for that reason; assert the failure envelope and a numeric `err.id` (`GrowPresets`).
- A test may assert the envelope and `err.id`. On `createTransactionWithToken` it may also assert the published message
  and its class.
- `retryWithAnotherSource` is not set for Grow. `סופי`/`לא סופי` is the retryability class the indicator would carry
  ([Durable State](../../core/payment-objects.md#durable-state)).
- Growin wallet SDK (browser, out of scope) client messages: `onFailure` `{"status": 0, "message": "תשלום נכשל"}`
  (payment failed), and `onError` `{"status": 0, "message": "לא ניתן לבצע עסקת תשלומים על כרטיס מסוג זה"}` (instalments
  not possible on this card type) and `{"status": 0, "message": "התשלום סורב"}` (payment refused).
