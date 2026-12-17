# Objects, Money and Time

How a provider object is identified, how its money and status are kept, how rows are ordered, and how the clock is
read.

## Object identity may be composite

A provider object has no single opaque id. Shared code must not assume that one string names an object.

| Provider  | Identity                                                                                                                                                                                         | Citation                                                                                                  |
|-----------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| Azericard | `(TERMINAL, ORDER)` before the answer. Completion and reversal use `(ORDER, RRN, INT_REF, TERMINAL)`. Status uses `ORDER`+`TERMINAL`. `providerObjectId` is `INT_REF`, which only the response carries | `doc/providers/azericard/README.md`, "Transaction Status", "Sales Completion", "Reversal"                 |
| Grow      | `transactionId`+`transactionToken`, and `processId`+`processToken`. A refund has an id and no token                                                                                              | `doc/providers/grow/README.md`, "Get Transaction Info", "Refund Transaction", "Get Payment Process Info" |
| Stripe    | one drawn id. Here the shared column **is** the identity                                                                                                                                         | `doc/providers/stripe/README.md`, "PaymentIntents"                                                        |

- The control read `state/{providerObjectId}` and `SimulatorProvider.state` take one string. Where the provider did not
  draw that string, it is a lookup convenience, not the identity.
- An Azericard merchant who lost the authorization response holds only `TERMINAL` and `ORDER`. It recovers the payment
  with the `TRTYPE=90` status inquiry, which finds the payment by `ORDER` within the terminal and a 24-hour window,
  answers `RRN` and `INT_REF`, and refuses when more than one payment matches (`provider/azericard/LookUpStatus.java`,
  `AzericardTimestamp.STATUS_WINDOW`). The pair is not unique across days: the last six digits of `ORDER` are unique
  per terminal per day (`doc/providers/azericard/README.md`, "Identifier Spaces").
- A provider must not expand a preset for a journey its identity cannot complete without saying so in the answer.
- A multi-step scenario keys on the flow, not on the object identity:
  [scenarios-and-faults.md](scenarios-and-faults.md#story-keys).

## Money keeps its lexical form

Money is not a scalar. Keep the exact lexical form of an amount from end to end; a numeric column plus a formatter is not
enough.

- Azericard's MAC prefixes each value with its length, so `10.00` and `10.0` sign differently. `AMOUNT` varies in form
  (`10`, `1.00`, `11.48`) and is echoed as received (`doc/providers/azericard/README.md`, "Authentication, Signing and
  Transport", "Shared Fields").
- Autra sends decimal reais, never integer cents (`doc/providers/autra/README.md`, "Amounts, Currencies and
  Identifiers"). Worldline sends minor units (`doc/providers/worldline/README.md`, "Create Payment With Stored Token").
  The same business amount therefore has two wire forms.
- Control API amounts are strings that keep their lexical form, with the currency beside them (`doc/core/README.md`,
  "Common Simulator Control API").
- A derived amount keeps the scale its arithmetic produced and is always written in plain notation, never as `1E+3`.

## Monetary state is a ledger

An object can be in more than one monetary state at once, so it is not a status plus totals. The control API carries an
ordered operation list and derives the balances from it (`doc/core/README.md`, "Common Simulator Control API").

- A Worldline capture of 2000 of 5000 with `isFinal=false` leaves 3000 both capturable and cancellable. A full refund
  lands on status `8`, `85` or `7`, so the status alone does not give the totals (`doc/providers/worldline/README.md`,
  "Maintenance State Rules").
- A row names one object: the object whose ledger holds it. `MonetaryOperation.createdObjectId` names a second object
  the operation **created**, and is otherwise null. Grow and Stripe refunds name the refund. An Azericard
  `/token/cgi_link` registration names the stored card `TOKEN`. Azericard completion and reversal, and every Autra and
  Worldline operation, name nothing.
- `ProviderObjectState` refuses an operation that names its own object, and the operation tables make that row
  unstorable.

## A refused operation does not move `updatedAt`

`updatedAt` is the time of the object's last change, not of the last request that addressed it. `LedgerClaim` probes,
claims, then records, and records only on `APPLIED`. A refused operation writes nothing: no row and no timestamp. A
repeated refused call shows up in the audit, not on the object (`doc/core/README.md`, "State response rules").

## Status mapping is not a static table

The normalized status depends on the native status, the scenario and the monetary state, so it cannot be a lookup map in
configuration.

- Worldline `CREATED`, `AUTHORIZATION_REQUESTED` and `CAPTURE_REQUESTED` map to `PROCESSING` or `UNKNOWN` depending on
  the scenario, and a `CAPTURED` payment maps by its refunded total (`doc/providers/worldline/README.md`, "Status
  Mapping").
- Autra publishes its status list and its webhook `productType` as open ("a lista pode crescer")
  (`doc/providers/autra/README.md`, "Card Payment Status Expectations").

## A vocabulary's absences are the provider's

A provider vocabulary may declare a fact absent only if the provider never carries it, not because the operations built
so far do not carry it. Azericard's only absence is `CUSTOMER_ID`, which is true of the provider. `ProviderVocabulary`
refuses an operation that carries a fact the vocabulary says is never carried. The other direction is not checked.

## Hosted sessions

The hosted-session lifecycle is not uniformly create, url, complete.

- Only Grow, Worldline and Autra return a hosted URL from a server-to-server create (`doc/providers/grow/README.md`,
  "Create Hosted Payment Process", `doc/providers/worldline/README.md`, "Create Hosted Tokenization",
  `doc/providers/autra/README.md`, "Card Session Creation").
- Azericard publishes no URL. Its card storage is a signed browser post to `/token/cgi_link` that carries 3-D Secure
  browser data, with no published TTL (`doc/providers/azericard/README.md`, "Card Storage and Stored-Card Payment").
- Stripe completes a SetupIntent through a client-secret flow (`doc/providers/stripe/README.md`, "SetupIntents").

### The payer page address is built where it is answered

- A provider that answers a hosted URL builds it from the token on the row and `simulator.public-base-url`: grow from
  `hosted_link`, autra from `page_token`, worldline from the `hostedTokenizationId` that is the row's own
  `providerObjectId`. Grow's create answers `url` and autra's answers `hostedCardUrl`, each computed where it is
  answered.
- No row keeps the built address (V81 drops grow's `hosted_page_url` and autra's `hosted_card_url`). Reason: the row
  keeps the token the address is built from, so a stored address is a derived value only its own mapper and insert
  touch. A derived address on a row is also the one shape `verifyNoPayerUrlAmongRelatedObjects` cannot see, since it
  reaches a screen as no constant of this build.
- Withholding the address from the trail: [withholding-and-redaction.md](withholding-and-redaction.md#response-declarations).

## Row order is a column, not a timestamp

A pinned clock gives every row of one exchange the same `created_at`. Reads that must reproduce a sequence order by a
monotonic arrival column, never by timestamp.

### A timeline is one store's order

The audit trail, the delivery queue, provider objects and keyed exchanges each number their rows on their own sequence,
and timestamps collide under a pinned clock. So a timeline is the audit trail in `seq` order. The ledger and the
callbacks appear in panels beside it, each in its own store's order. A screen must not invent a position for a row its
store never ordered. A queued callback has no trail row, and a status change has no row at all.

## A time source is recognized by its shape

A determinism rule matches any call that reads the host clock, however it is spelled (`now(zone)`, `Clock.system`,
`new Date()`, `System.nanoTime()`). It does not use a list of method names.
