# Objects and Money

How a provider object is identified, how its money and status are kept, how its rows are ordered, and how time is read.

## Object identity may be composite

Shared code must not assume that one string names an object. Example: Azericard identifies a payment by
`(TERMINAL, ORDER)` before the answer, completion and reversal by `(ORDER, RRN, INT_REF, TERMINAL)`, and status by
`ORDER`+`TERMINAL`; its `providerObjectId` is `INT_REF`, which only the response carries
([azericard, Transaction Status](../providers/azericard/payments.md#transaction-status),
[Sales Completion](../providers/azericard/payments.md#sales-completion),
[Reversal](../providers/azericard/payments.md#reversal)). Where a provider draws one id (Stripe), the shared column is
the identity.

- The control read `state/{providerObjectId}` and `SimulatorProvider.state` take one string. Where the provider did not
  draw that string, it is a lookup convenience, not the identity.
- An Azericard merchant who lost the authorization response holds only `TERMINAL` and `ORDER`. It recovers the payment
  with the `TRTYPE=90` status inquiry, which finds the payment by `ORDER` within the terminal and a 24-hour window,
  answers `RRN` and `INT_REF`, and refuses when more than one payment matches (`provider/azericard/LookUpStatus.java`,
  `AzericardTimestamp.STATUS_WINDOW`). The pair is not unique across days: the last six digits of `ORDER` are unique
  per terminal per day ([azericard, Identifier Spaces](../providers/azericard/fields.md#identifier-spaces)).
- A provider must not expand a preset for a journey its identity cannot complete without saying so in the answer.
- A multi-step scenario keys on the flow, not on the object identity:
  [scenarios-and-faults.md](scenarios-and-faults.md#story-keys).

## Money keeps its lexical form

Keep the exact lexical form of an amount from end to end; a numeric column plus a formatter is not enough.
`kernel/money/Amount.java` holds the value as a string.

- Azericard's MAC prefixes each value with its length, so `10.00` and `10.0` sign differently. `AMOUNT` varies in form
  (`10`, `1.00`, `11.48`) and is echoed as received
  ([azericard, Authentication, Signing and Transport](../providers/azericard/signing.md#authentication-signing-and-transport),
  [Shared Fields](../providers/azericard/fields.md#shared-fields)).
- One business amount has several wire forms: Autra sends decimal reais, never integer cents
  ([autra, Amounts and Field Formats](../providers/autra/acquiring/identifiers.md#amounts-and-field-formats)), while Worldline sends minor units
  ([worldline, Create Payment With Stored Token](../providers/worldline/payments.md#create-payment-with-stored-token)).
- Control API amounts are strings that keep their lexical form, with the currency beside them
  ([state response rules](../core/payment-objects.md#state-response-rules)).
- A derived amount keeps the scale its arithmetic produced and is always written in plain notation, never as `1E+3`
  (`Amount.of` writes `toPlainString()`).

## Monetary state is a ledger

An object can be in more than one monetary state at once, so it is not a status plus totals. The control API carries an
ordered operation list and derives the balances from it ([state response rules](../core/payment-objects.md#state-response-rules)).

- A Worldline capture of 2000 of 5000 with `isFinal=false` leaves 3000 both capturable and cancellable
  ([worldline, Maintenance State Rules](../providers/worldline/maintenance-operations.md#maintenance-state-rules)).
- A row names one object: the object whose ledger holds it. `MonetaryOperation.createdObjectId` names a second object
  the operation **created**, and is otherwise null. Example: a Grow or Stripe refund names the refund; a capture names
  nothing.
- `ProviderObjectState` refuses an operation that names its own object, and the operation tables make that row
  unstorable.

## A refused operation does not move `updatedAt`

`updatedAt` is the time of the object's last change, not of the last request that addressed it. `LedgerClaim` probes,
claims, then records, and records only on `APPLIED`. A refused operation writes nothing: no row and no timestamp. A
repeated refused call shows up in the audit, not on the object ([state response rules](../core/payment-objects.md#state-response-rules)).

## Status mapping is not a static table

The normalized status may depend on the monetary state as well as the native status, so it cannot be a lookup map in
configuration. Example: a Worldline `PENDING_CAPTURE` payment holding a capture and a capturable remainder is
`PARTIALLY_CAPTURED` (`provider/worldline/WorldlinePayment.java:normalizedStatus`;
[worldline, Status Mapping](../providers/worldline/statuses.md#status-mapping)). A provider's status list may also be
open: Autra publishes its status list and its webhook `productType` as open ("a lista pode crescer")
([autra, Status of an Open Reservation](../providers/autra/acquiring/card-payment-status.md#status-of-an-open-reservation),
[Events and Envelope](../providers/autra/acquiring/webhooks.md#events-and-envelope)).

## Ordering and time

### Row order is a column, not a timestamp

A pinned clock gives every row of one exchange the same `created_at`. Reads that must reproduce a sequence order by a
monotonic arrival column, never by timestamp.

### A timeline is one store's order

The audit trail, the delivery queue, provider objects and keyed exchanges each number their rows on their own sequence,
and timestamps collide under a pinned clock. So a timeline is the audit trail in `seq` order. The ledger and the
callbacks appear in panels beside it, each in its own store's order. A screen must not invent a position for a row its
store never ordered. A queued callback has no trail row, and a status change has no row at all.

### Time and randomness come from the kernel

Read time only through `kernel.clock` and produce randomness only through `kernel.ids`. `ArchitectureRulesTest`
(`wall_clock_time_is_read_only_by_the_simulator_clock`, `randomness_is_produced_only_by_the_id_generator`) refuses
elsewhere any `java.time` `now`, a system `Clock` factory, `System.currentTimeMillis` or `nanoTime`,
`Calendar.getInstance`, and a no-argument `Date` or `GregorianCalendar`.
