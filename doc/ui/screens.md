# Required UI Areas

What each screen shows and what a tester can do on it. The rules every screen follows are in
[`screen-rules.md`](screen-rules.md).

## Dashboard

Shows the active test run, provider availability, recent provider traffic, pending hosted sessions, pending
captures/refunds/webhooks, failed callbacks and active scenarios. From it a tester switches or creates a run, resets it,
creates a scenario, seeds a payment method, and opens the sessions queue and the audit.

Its run list offers each run a reset and a removal, so it lists only runs a tester can configure. It holds no row for the
reserved run `UNKNOWN` (`JdbcAuditTrail.theRunsNewestTouchFirst` excludes it in SQL); that namespace is read on the
[Audit](#audit) and Correlation screens.

## This test run

One view per PSP: a summary of the account configuration, route base URLs to copy, the supported operations, current
objects, active scenarios, and provider-specific tools.

## Payment Methods

Seeds a fixture for a provider, account and customer, with its type, alias, card facts, a default scenario and the
provider-native ids the provider reads. The list shows those ids beside each fixture (`PaymentMethodForm`). A fixture is
seeded or removed and nothing else: no detach, no disable (`PaymentMethodController.seedThePaymentMethod`,
`PaymentMethodController.removeThePaymentMethod`).

## Hosted Sessions

A panel of the Payments screen (`/ui/objects`), not a screen of its own. For each pending session: provider, test run,
account, the id the provider answered with, customer and order correlation, amount and currency, requested operation,
created and expiry times, and status. An expiry is measured against the run's clock.

Tester actions:

- take the payer step as `PAID` with a card fixture, as `DECLINED`, or as `ABANDONED` (`PayerOutcome`);
- send the payment's callback now from its callback panel.

The provider-native ids are text on the row, for a tester to read off.

Not a session action:

| Want                                   | Where                                                                                     |
|----------------------------------------|-------------------------------------------------------------------------------------------|
| a delayed callback                     | scheduled on `/ui/webhooks`                                                               |
| hold versus save the method            | chosen when the payment is started                                                        |
| a decline with a chosen provider error | a scenario rule                                                                           |
| an expired session                     | advance the run's clock past its deadline ([Time Travel / Clock Control](../core/testing-support-features.md#time-travel--clock-control)) |

## Payments and Orders

Shows the provider payment id, merchant reference, customer, payment method, amount, the captured, cancelled and refunded
balances derived from the operation list, the operation history, native and normalized status, and the available next
actions.

- Object actions: capture or complete a hold, cancel or reverse a hold, refund a captured payment. These are all there
  are; any other value is refused (`ObjectAction.declared`).
- A callback is sent or replayed from the payment's callback panel.
- A step the provider itself names is taken from the follow-up panel (`FollowUp`).
- Forcing a status change and triggering a reconciliation response are reachable from nowhere: no control-API route, no
  provider route and no service performs either. Nothing marks an object unknown or for review.

## Scenarios

A rule is written, deleted, or copied with edits applied (`ScenarioController.write`, `ScenarioController.delete`,
`ScenarioDiffController.copy`). A change is a new rule: no edit in place, no disable. A write chooses the provider and
operation, the match conditions, the response or fault action, a delayed terminal state, the delivery plan and the
priority. Recent matches are a link to `/ui/audit` filtered by the rule's id (`templates/scenarios.html`).

## Webhook and Callback Delivery

- Lists scheduled and completed deliveries, with the target URL, event id, the id the provider answered with, status
  and attempt count.
- Retry now, replay the same event id, send a duplicate, send out of order.
- Inspect the sanitized payload and headers. Signature validation material is shown only at a safe level, never with
  secrets.
- Gaps: [Webhook / Callback Lab](../core/testing-support-features.md#webhook--callback-lab).

## Audit

- Filters: provider and test run from the bar; account, origin, direction, audit id, the id the provider answered with,
  scenario id, HTTP method and status, and time range (`kernel/audit/AuditQuery.java`). Order id and customer are not
  filters.
- Shows the provider request and response, the matched scenario, latency and fault details, and links to related
  objects and attempts.
- An empty page names the narrowing that answered nothing only when that narrowing is the only one asked for and no
  cursor was carried in; otherwise it says only that nothing matches. Emptiness alone cannot tell an absent row from one
  another filter excluded or one the cursor has passed (`ui/AuditScreen.java`).
- `/ui/audit` exports nothing (`templates/audit.html`). The sanitized export for a bug report is per payment, on
  `/ui/repro-bundle`.

### The Reserved Run `UNKNOWN`

- Read only on `/ui/audit` and `/ui/correlation`, the two screens whose whole subject is the trail of one namespace
  (`Selection.ofAScreenWhoseSubjectIsTheTrail`). Each links to the other and to the namespace itself.
- The screen reading it carries one panel saying what put those rows there, what a tester changes about them, and how
  to read a test run again (`ui/TheReservedRunOnAScreen.java`), each in a block of its own so the actionable sentence
  is not buried in a paragraph of reasons.
- Every other screen resolves its run with `Selection.of`, which refuses the id. `/ui`, `/ui/timeline`,
  `/ui/idempotency` and `/ui/pairing` declare no write mapping and still refuse it: each shows what one test run holds,
  and nothing of a run's own is stored under the reserved id, so the page would be empty. `/ui/reads` declares no
  write mapping either, but performs the provider's own read under read mappings, which leaves a trail row, so it
  writes whatever it is pointed at.
- The refusal carries the fact the store would throw on, the box a run is typed into with a value that box accepts, the
  run an empty box reads, and the two screens those requests are read on
  (`ui/TheReservedRunOnAScreen.theRefusalOfAScreenThatShowsWhatARunHolds`). Every rail link on the screen reading the
  namespace carries the reserved id, so the refusal is where a tester who clicks one meets the way back.

## Configuration

`/ui/configuration` writes provider accounts with their credentials and callback targets, route aliases, the clock, and
the settings a provider declares, one field per declared setting (`ui/ConfigurationController.java`,
`ui/AccountFormController.java`, `ui/SettingsForm.java`).

- Shows the permissive-auth modes, off unless enabled, and shows header-based test-run routing separately from them,
  because it routes and does not authenticate.
- The public base URL, the default test run and the webhook retry schedule are startup properties
  ([Run the application](../../README.md#run-the-application)). The screen shows them and writes none of them. It names
  each retry delay in words, because that row is read by a tester and nobody else.
