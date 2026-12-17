# Grow Holds (J4/J5)

A `chargeType=2` process leaves a hold (J5, native `11`). This file covers settling it (J4), its capture window and
automatic void, and voiding it. "Settle" and "void" are used as defined in
[Terminology](README.md#terminology-settle-versus-void). Evidence classes: [README](README.md#evidence-classes).

## Settle Suspended Transaction

`POST /api/light/server/1.0/settleSuspendedTransaction`, the J4 leg. Fields (rule): `userId`, `transactionId`,
`transactionToken` and `sum`, plus optional `productData[0][...]` and `pageField[invoiceName]`.

- A partial settle is allowed: "Release part of the money from J5 as needed (You can release any sum from the frame
  catch)" (rule, delayed-payment-overview).
- The ceiling is disputed: `804` (the settled amount may not exceed the hold) against `814` (up to 30% above). The
  default follows `804`, which is also Grow's own failure example for this endpoint. `settlementCeiling` selects the
  other.
- Success returns the [transaction record](token-charges.md#create-stored-card-transaction) with `statusCode` `"2"` and
  `status` `שולם`, and every scalar is a string (example, Postman and delayed-payment-response-2).
- Grow publishes two failure examples for this endpoint: `804` (Postman) and `819`,
  `אין באפשרותך לבצע תשלום כעת  \נסה בשלב יותר מאוחר` (delayed-payment-response-2). `819` is in no table.
- A scenario naming `819` is answered with `err.id` `819` and an empty `err.message`, not Grow's published Hebrew:
  `GrowErrors.chosenByScenario` carries wire text for the token-charge declines of `GrowDecline` alone and falls back
  to `NO_WIRE_TEXT_RECORDED`, `""`. Assert `err.id`.
- `803`, `808` and `810` are table rows about release, and `813` is a row about charging. Assigning any of them to
  this endpoint is an inference from the Hebrew.
- The simulator returns the same `transactionId` and `transactionToken` it was sent. That is an assumption, because the
  published pairs use unrelated placeholder ids (Postman: `1234123412341234` answered by `236251`).

| Check (simulator order)                               | Code                                     |
|-------------------------------------------------------|------------------------------------------|
| `sum` missing, zero, negative, non-numeric            | `707` (published row, assignment probed) |
| missing `userId`, `transactionId`, `transactionToken` | `54`                                     |
| unknown `userId`                                      | `743` (probe)                            |
| unknown transaction or token                          | `813` (decision)                         |
| not a hold                                            | `810`                                    |
| already settled                                       | `808`                                    |
| past `captureWindow` or `automaticVoidAfter`          | `803`                                    |
| above the ceiling                                     | `804` or `814`                           |

## Capture Window and Automatic Void

The request has no hold-lifetime field. Grow's figures disagree:

| Source                   | Figure                                                                                                           |
|--------------------------|------------------------------------------------------------------------------------------------------------------|
| delayed-payment-overview | "J5 transactions have a timeframe of up to 7 days", "If no J4 transaction is made, J5 will automatically release after 10 days" |
| WooCommerce plugin guide | `במצב J5 ניתן לערוך את הסכום לחיוב עד 72 שעות מרגע הרכישה`, the amount can be edited for up to 72 hours          |
| Postman overview         | "J5 up to 3 days."                                                                                               |

- The defaults follow the portal: `captureWindow=P7D` and `automaticVoidAfter=P10D`.
- The Postman figure is the weakest of the three: the collection the portal links is titled "Meshulam API" and its
  server is `sandbox.meshulam.co.il`, so it carries the legacy brand and is not a statement Grow makes under its own name.
- Grow publishes no rule binding the two spans: it states 7 days and 10 days under two separate headings and never
  relates them, and on its WooCommerce property the two figures are equal. The simulator refuses no combination of the
  two and takes whichever span closes first, which the `automaticVoidAfter` field says on the form.

| Stage                     | Native | Normalized          | `capturesAccepted`   |
|---------------------------|--------|---------------------|----------------------|
| within the capture window | `11`   | `READY_FOR_CAPTURE` | true                 |
| past the capture window   | `11`   | `READY_FOR_CAPTURE` | false (settle `803`) |
| past the automatic void   | `11`   | `CANCELLED`         | false                |

Grow publishes no native status for an expired hold. `4`, "Canceled before transmission", is the only candidate, and
the simulator keeps `11`.

### Bounds on the Spans

Neither span is a field of Grow's API: two independent enumerations of every field on Grow's reference pages (101 and
116 distinct names) found no request or response field that sets or reports a hold lifetime. Both spans are
configuration this simulator invented, so every bound on them is a simulator decision. Grow publishes no minimum for
either span, though it does for instalments, `chargeDay` and refund counts.

| Bound                          | Evidence | Reason                                                                               |
|--------------------------------|----------|--------------------------------------------------------------------------------------|
| longer than nothing            | decision | a hold whose span closes at or before the moment it is created can never be captured. An expired hold is reached instead by stating a span a test can outlive and moving the clock past it |
| at most 365 days               | decision | the simulator holds a span, not a deadline, and reads a deadline by adding the span to the hold's creation instant; far enough out `Instant.plus` throws instead of answering. None of Grow's three figures is adopted as this bound: each is phrased as a ceiling on the product and they disagree |
| a whole number of microseconds | decision | the column keeps a span as a Postgres `interval`, whose resolution is a microsecond, so a span stated more finely is not the span that would be stored |

- Every bound is enforced in `GrowHoldWindow` (in `of` for a value a caller states, and in the canonical constructor so
  that a row read back from the store cannot carry one either) and again by a check constraint on each column.
- The two agree in both directions for every text the provider can write: all 75 canonical forms a provider-accepted
  span prints as are admitted by the column, and the column admits nothing `Duration.parse` cannot read.
- The column's predicate is narrower than `Duration.parse`, and the migration carrying it resets what the predicate does
  not admit (decision). `Duration.parse` also reads `+PT1H`, `pt1h`, `PT+1H` and `PT0,5S`, which are spans inside the
  floor; the predicate is case-sensitive, sign-free and knows no comma decimal, so a row holding one of those four is
  reset to the published default rather than kept.
- Only a row backfilled by `V27` can hold such a text: `JdbcGrowAccounts` writes `Duration.toString()`, which is always
  the canonical `PT...` form, so no route produces one.

## Voiding a Suspended Transaction

No void endpoint exists for a card hold. Cancel exists for Bit only (`pageCode`, `processId`, `processToken`), under
two published paths: `POST /api/light/andriod/1.0/cancelBitTransaction/` (portal) and
`POST /api/light/server/1.0/cancelBitTransaction` (Postman). The simulator serves the Postman path only and always
refuses it with `730`. Grow's instruction is "you can release J5 by performing a J4 transaction and an immediate
refund".

- The void path is to settle the full held amount and then [refund](refunds.md#refund-transaction) the same amount on
  the same day. That refund is a cancellation, so a partial void cannot be expressed (`130`).
- A second void attempt fails on the settle leg with `808`.
- The native end state is undocumented: no example of a same-day full refund exists. The simulator always emits `3`
  (the only value Grow shows for a refund) and normalizes it to `REFUNDED`. Tests should assert the normalized state.
  Grow enumerates `4`, "Canceled before transmission", and nothing here writes it
  ([Native Status Codes](status-mapping.md#native-status-codes), `GrowNativeStatus`).
- A partial settle followed by a refund leaves the remainder in a state Grow does not describe.
- Reconciliation: after the settle, `getTransactionInfo` on the original is expected to report `2` (no published example
  of a settled row). After the refund, nothing can be read back through the provider API. The simulator exposes both rows
  and the `refundedTransactionId` link through the control API. A lost refund response must never be re-issued, because
  `210` rejects it.
