# Scenarios

Rules that decide how a provider answers a request or delivers a callback, the stories that sequence them, the presets
that expand into them, and comparing two rules. Routes are in the [routes table](README.md#routes).

## Scenario rules

A rule has `priority`, `match` and `action`, and optionally `story`, `keyedOn`, `whenState` and `thenState`.

`match` fields: `merchantId`, `orderId`, `providerObjectId`, `customerId`, `paymentMethodId`, `amount` (exact string),
`currency`, `operation` (spelled as the provider spells it on the wire), `eventType` and `header` (`DeclaredMatch`,
`ScenarioGrammar.matchOf`). A payment method is matched by `match.paymentMethodId` alone: a card token and a masked
fixture card alias are no match facts.

A validation or configuration error, an invalid credential or signature, and a duplicate or idempotency conflict come
only from a request that really is invalid, never from a rule.

A `match` field other than `header`, a `story`, a `whenState` or a `thenState` holding a NUL is `400`. A scenario id
holding one finds no rule.

| `action.type`                          | Effect                                                                                                    |
|----------------------------------------|-----------------------------------------------------------------------------------------------------------|
| `FIXED_SUCCESS`                        | the operation succeeds                                                                                    |
| `TERMINAL_FAILURE`                     | a decline carrying `providerCode` in the provider's vocabulary                                            |
| `TRANSPORT_FAULT`                      | the operation runs, then `fault` (`SERVER_ERROR`, `TRUNCATED_BODY`, `CORRUPTED_BODY`, `DROPPED_CONNECTION`, `DELAYED_RESPONSE`) replaces the answer. `SERVER_ERROR` needs `httpStatus`. `DELAYED_RESPONSE` needs `delayMs`, capped by `simulator.fault.longest-delay` |
| `TRANSPORT_FAULT_INSTEAD_OF_OPERATION` | the fault answers and the operation does not run                                                          |
| `PROCESSING_THEN_TERMINAL`             | the provider's processing state now, the terminal one after `settlesAfterMs` on the run's clock. `providerCode` makes it a decline. An optional `fault`, with its `httpStatus` or `delayMs`, damages the processing answer after the operation ran, as on `TRANSPORT_FAULT`. Needs `match.operation` of an operation that reports a processing state |
| `DELIVERY_DELAYED`                     | hold a delivery `delayMs` before its first attempt                                                        |
| `DELIVERY_DUPLICATED`                  | post a delivery twice under one event id                                                                  |
| `DELIVERY_DROPPED`                     | record a delivery as dropped and never post it                                                            |

- A provider's vocabulary may declare the failure codes each operation answers; otherwise every operation answers every
  code the provider declares; `GET /operations` answers each operation's in `failsWith`. A vocabulary declaring
  them for some operations declares them for every one. A rule naming `match.operation` is judged by that
  operation's codes alone, so it may name a code outside the provider-wide list; one that operation does not answer is
  refused `422`, naming both. A rule naming no operation is judged by the provider-wide list, and its `providerCode`
  matches only the operations that answer that code: elsewhere it is no match, the next rule or the provider's default
  decides, and its story does not move.
- A delivery rule narrows only on `merchantId`, `providerObjectId` and `eventType`, and takes no `story`.
  `match.eventType` is refused on a request rule.
- `action.failuresBeforeSuccess` and `action.terminalStatus` are refused. A retry-then-success is a two-step story.
- Out-of-order delivery is a delay on the earlier of two deliveries.
- Precedence: the highest `priority`, then the most match fields named (a `whenState` counts as one), then the newest
  rule (`ScenarioRule.THE_ORDER_THE_ENGINE_CONSULTS_THEM`). A `match.header` rule, e.g. on `X-Simulator-Scenario`, is
  ordered like any other and wins nothing outright, and neither does a named `scenarioId`.
- The audit names the one rule that decided an exchange, in `scenarioId`, and not the rules it was ranked against
  (`AuditRecord.scenarioId`, `ScenarioEngine.theStepThisRequestIsOwed`).

### Stories

- `story` is required by `keyedOn`, `whenState` and `thenState`. Every story starts in `Started`. `thenState` must
  differ from `whenState`.
- `keyedOn` is `FLOW` (default, the key the provider resolves) or `TEST_RUN`.
- A flow key is `<space>:<id>`. The space is lower-case letters, digits and hyphens, starting with a letter. The key is
  not blank, has no NUL, no unpaired surrogate, and at most 512 code points.
- A flow-keyed story may not span an operation whose object may replace its id (Worldline capture and cancel). Keyed on
  `TEST_RUN`, it may.
- A configured value a provider spells into a key (an Azericard terminal) is checked at `PUT /config`, `422` naming the
  property (`StoryKey.rejectWhatNoStoryKeyCanCarry`; [refused before anything is written](../design-constraints/accounts-and-transactions.md#refused-before-anything-is-written)).

## Scenario Presets

The presets are `card-add-success`, `card-add-failed`, `card-add-callback-delayed`, `preauth-success-capture-success`,
`preauth-success-capture-decline`, `preauth-success-capture-timeout-then-success`, `capture-accepted-response-lost`,
`cancel-hold-success`, `refund-full-success`, `refund-partial-then-full`, `psp-5xx-then-success`, `webhook-delayed`,
`webhook-duplicate`, `webhook-out-of-order`, `webhook-invalid-signature`, `status-lookup-processing-then-success` and
`status-lookup-processing-then-failed`.

- A preset expands into explicit rules over the provider's own operations, so the same name expands differently for
  each provider. The preview shows the rules before anything is saved.
- A preset the provider's contract cannot express is refused, writes no rule, and the refusal says what is missing in
  the provider's own words. `preauth-success-capture-timeout-then-success` and `webhook-invalid-signature` expand for
  no provider at all.
- A preset asserts nothing, and its rules carry no amount.

On screen, `/ui/scenarios` offers each preset with what it writes for the provider on screen, in words read off that
provider's own expansion of it (`APresetInWords`):

- One line per rule, never joined into a sequence, because a preset's rules wait for the calls they narrow on and the
  expansion says nothing about which call comes first.
- A line for a rule that is a step of a story names the story, what it is kept per (`FLOW` reads "the flow of one
  call", `TEST_RUN` "the whole test run") and the states the step is taken at and leaves.
- The chooser carries the preset's name and how many rules it writes.
- A provider may add provisos beside the lines, in its own words, for what its rules do that the lines do not say, and
  the screen shows them under the lines (`PresetExpansion.Rules.provisos`).
- The words are computed from the expansion on every render. `APresetInWords` refuses rather than renders when a rule carries something the words do not read: a `match`
  narrowing other than the operation and the event type, a header narrowing, an action that shapes a call on a rule
  naming no operation, or an action that shapes a delivery on a rule naming one. Each provider's control test renders
  every preset, so a narrowing the words cannot read fails the build.

How a preset expands for one provider, where the expansion is not obvious from the name (for example a hold
cancelled by a settle and a refund where the provider has no void), is in that provider's contract.

## Scenario Diff

`GET /__simulator/{provider}/scenarios/{scenarioId}/diff?against=` (with optional `againstProvider` and
`againstTestRunId`) compares two rules of one provider, field by field. `POST .../scenarios/{scenarioId}/copy` writes a
new rule from one with the edits applied, given as an `edit` map and a `clear` list. Screens: `GET /ui/scenarios/diff` and
`POST /ui/scenarios/diff/copy`.

- The answer lists the properties that differ, those alike, and the dimensions a comparison cannot reach.
- A header is compared by name only. Its value is withheld.
- `404` names the missing side. `400` if `against` is absent; an empty `against=` is looked up and answers `404`.
  `422` for rules of two providers.
- Not compared: resting state, the delivery plan beyond one delivery, damaged wire bytes, and a story's current state.
