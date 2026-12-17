# Screen rules

Payer addresses: [`payer-addresses.md`](payer-addresses.md). Form fields and refusals:
[`forms-and-refusals.md`](forms-and-refusals.md).

## UI principles

- `/ui` opens **This test run**, a working view of one run, not a landing page. The Dashboard is `/ui/dashboard`
  (`WorkbenchController`, `TheRail.theScreensThisSimulatorCarries`).
- Screens are built for scanning, filtering and fast operation. Dense tables are preferred for audit and state.
- Every state-changing action is explicit and needs a `confirm`.
- Nothing is hidden: scenarios, provider state and scheduled actions are all visible.
- Provider-native terms and normalized terms appear side by side.
- The screens work on desktop and tablet. Mobile is secondary.
- For any audited request, the UI shows which scenario matched and why.
- The UI shows data age and object counts.
- The UI lets a tester choose the active test run.
- A tester needs no database ids. The UI shows enough native ids to match the client's logs, and shows exactly what a
  completion will produce. Ambiguous correlation is flagged `UNKNOWN` and needs an explicit choice.

## Coverage and credentials

- The UI covers what the API covers and no more. A screen action exists only where a call already does.
- No screen asks for a credential. Where a request would be signed with a key the simulator does not hold, the screen
  says the payment does not travel the signed wire.
- A screen action skips the provider's credential and signature checks, so it cannot exercise a credential failure.
- A `match.header` rule never fires from a screen. The screen lists the run's header rules.
- A card is shown as brand, last four digits, expiry and alias, never as a number.
- A screen withholds, it does not redact. Redaction happens on write and reads return what was stored, so a screen never
  redacts again and never reverses a redaction
  ([one redaction mechanism](security-and-runtime.md#non-functional-requirements)). It decides only what is visible,
  and applies that uniformly: a field's name and how many times it was sent are always shown; its value only in the one
  record that was opened, and only when asked for by name. The trail keeps `pageField[...]` personal data in clear.
- A screen finishes a hosted page by the id it printed. No screen source or template writes a payer page's address
  ([`payer-addresses.md`](payer-addresses.md)).
- A payer page a provider hands out (Grow's `/far`, Worldline's `hostedTokenizationUrl`) is a provider route, not a
  screen, and none of these rules apply to it: it is built for a phone, may be framed, and takes a card by alias.

## Actions and the trail

- A capture or refund must name an amount. A cancel takes none. An action that no longer applies is not offered.
- A screen action writes one `UI` trail row and no provider exchange rows. An action the provider refused writes
  nothing. An action a scenario rule refused writes one row that names the rule.
