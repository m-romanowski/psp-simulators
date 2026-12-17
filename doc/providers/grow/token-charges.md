# Grow Stored-Card Charges

## Create Stored-Card Transaction

`POST /api/light/server/1.0/createTransactionWithToken` (rule: create-transaction-with-token-4, and the Postman
`Payment With Token` request).

| Field                                     | Rule and wire                                                                                                               |
|-------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------|
| `cardToken`, `userId`                     | required. `pageCode` is not a field                                                                                         |
| `sum`, `description`                      | required                                                                                                                    |
| `paymentType`                             | required: `1` "Direct Debit (הוראת קבע)" (parameter mapping) or "Recurring Payments" (token page), `2` regular, `4` payments. Required present and never read: every response renders the constant `2`, and the unpaid process row `0` (decision) |
| `transactionUniqueIdentifier`             | required. A positive 32-bit whole number with no leading zeros, else `1013`. Absent (or `0` in the simulator): `104` (probe) |
| `pageField[fullName]`, `pageField[phone]` | required                                                                                                                    |
| `pageField[email]`, `pageField[invoiceName]`, `pageField[invoiceLicenseNumber]` | optional                                                              |
| `paymentNum`                              | published "optional -Determine payments number. 1-12". **Required on the wire:** omitting it answers `חסרים נתונים:paymentNum` (probe). The simulator requires it. Instalments are not modelled: the value changes nothing (`allPaymentsNum` is always `1`) |
| `transactionGroupIdentifier`              | optional                                                                                                                    |
| `cField1`..`cField9`                      | optional, echoed by `getTransactionInfo`                                                                                    |

Rules:

- A repeat of `transactionUniqueIdentifier` is "rejected outright regardless of the status of the first request with
  this ID" (rule). A `transactionGroupIdentifier` already carried by a successful payment is rejected (rule). Grow
  publishes no code for either. The simulator answers both with `712`, `העסקה כבר בוצעה`, the transaction was already
  carried out (decision).
- Both are duplicate-detection keys on the [idempotency inspector](../../core/audit-trail.md#idempotency-inspector),
  scoped as above; `transactionId`, with its `transactionToken`, is the correlation key (a refund has an id and no
  token). No true or current-state key, no published rule for a differing payload; `processId`/`processToken` are not
  keys and the retrace writes no keyed record (`GrowKeyMechanisms.MECHANISMS`). The simulator declares `match.orderId`
  absent for grow, so a scenario cannot match on an order id (`GrowOperations.NO_ORDER`).
- "Tokens can be saved for up to 180 payments" (rule, token page). No code is published for the 181st charge, and the
  simulator does not enforce the limit.
- Unknown token: `140`, `לא ניתן לבצע תשלום עם טוקן, קוד מזהה טוקן אינו תקין` (example, not in the error table).
- A decline or failure carries no `status`/`statusCode` pair, only the envelope ([Declines](errors.md#declines)).
- Probe, with credentials that match no business: a missing `userId`, `cardToken`, `paymentType` or `paymentNum` answered `54`; a missing
  `description`, `pageField[fullName]` or `pageField[phone]` did **not**. The caller matched no business, so whether
  Grow checks those three after the credential is unknown. The simulator enforces the published table and answers `54`
  for those three as well (decision).
- A NUL in `description`, `pageField[fullName]`, `pageField[phone]`, `pageField[email]` or
  `transactionGroupIdentifier` is answered `54` naming that field, checked right after the required fields (decision,
  as on [Create Hosted Payment Process](hosted-payment.md#create-hosted-payment-process)).
- Order in the simulator: `sum` (`707`), required fields (`54`), identifier (`104`, `1013`), credential (`880`), token
  (`140`), then the outcome.
- The transaction a token charge creates carries no `processId`, so `relatedObjects` names the business and never the
  process whose payer saved the card. That is Grow's response shape.
- On the [payment timeline](../../core/audit-trail.md#payment-timeline) a `cardToken` finds the process that saved it,
  never a charge made with it, and no grow object lists an order reference (`GrowProcessObject`, `GrowProvider`).

Success: the [Transaction Record](transport-and-credentials.md#transaction-record), as shown there.

### Starting a Token Charge from the Wizard

One of the three ways the wizard starts a payment, under the wire name `createTransactionWithToken`
(`GrowOrigination.A_SAVED_CARD_CHARGE`), and the only one that leaves a payer no page: Grow charges the card as it
answers.

- The wizard asks for `cardToken`, `sum`, `description`, `paymentType`, `paymentNum`, `transactionUniqueIdentifier`,
  `transactionGroupIdentifier` and the three `pageField[...]`. It sends `userId` from the account, and sends no
  `pageCode` and no `chargeType`, because this call reads neither.
- The `cardToken` box suggests the cards the finished processes of that test run saved on that account, labelled by the
  process and the payer that saved each one, so nothing has to be typed to charge one
  (`WhereAFieldsValuesComeFrom.THE_VALUES_THIS_TEST_RUN_HAS_ALREADY_PRODUCED`,
  `SimulatorProvider.theValuesThisTestRunHasAlreadyProducedFor`).
- The box still takes any token, because Grow is what reads that value: a token the business never saved is answered
  `err.id` 140, a refusal a tester reaches by typing one.
- A charge is recorded with the origin it was asked through: `UI` for one a tester clicked, `PROVIDER_API` for one a
  client sent.

## Retracing a Token Payment by the Caller's Own Identifier

`POST /api/light/server/1.0/getTokenTransactionsByExternalIdentifiers/`. Fields (rule): `userId`, `cardToken` and
`transactionUniqueIdentifier` are required, and `transactionGroupIdentifier` is optional. This is how a caller recovers
from a timed-out stored-card charge without the lost `transactionId`/`transactionToken`.

Grow publishes no response example. Everything below is a decision:

- success is `data.transactions[]`, and each row is the all-string record of
  [Get Payment Process Info](lookups.md#get-payment-process-info),
- no matching charge, or a declined charge, answers `status=1` with an empty `transactions[]`,
- a `transactionGroupIdentifier` that is sent must match the charge's group,
- rejections reuse the codes of `createTransactionWithToken`: `54` for missing `userId`/`cardToken`, then `104`,
  `1013` and `880` from the probe, and the published example `140` for a token the business never saved.

### On the "Look a payment up" Screen

The **Look a payment up** screen draws the reads a provider declares and performs the one a tester picks
(`GrowReads.DECLARED`, `kernel/spi/DeclaredRead`). Grow declares this route as one question, "Find out whether a charge
on a saved card went through", asked with the two identifiers a merchant sent itself:

| Field                         | How the screen fills it                                                                                    |
|-------------------------------|------------------------------------------------------------------------------------------------------------|
| `cardToken`                   | a box suggesting the cards the finished processes of this test run saved on the account, taking any token as the [wizard's](#starting-a-token-charge-from-the-wizard) does |
| `transactionUniqueIdentifier` | typed, because it is the merchant's own number, and an identifier nobody sent is what reaches the empty answer |
| `userId`                      | the account's credential, declared under `DeclaredRead.fieldsItFillsInItself` with the sentence `GrowReads.THE_MERCHANT_IS_THE_ACCOUNTS_OWN`, because a field the simulator fills in is one the port refuses to also ask a tester for |

- The answer shows the row's members under Grow's names. There is no panel for the identifiers asked with.
- The empty answer is drawn as Grow's own answer with the sentence that says what it means, not as a blank panel: this
  read declares an empty answer as one it gives, because an empty `data.transactions[]` is what a charge nobody
  retraced leaves.
