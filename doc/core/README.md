# Core: Control API and Shared Rules

The provider-neutral control API (`/__simulator/{provider}`), the screens a tester drives it from (`/ui`), and the rules
every provider shares. Each provider's contract, and every place it departs from the vendor, is in that provider's
directory.

Every request and response schema of the control API is in the generated OpenAPI documents, browsable at
`/openapi/index.html` (sources under `src/main/resources/static/openapi/`). `verifyOpenApi` fails the build when they
disagree with the code, so no file here carries a JSON schema.

| Question                                                                                     | File                                                   |
|----------------------------------------------------------------------------------------------|--------------------------------------------------------|
| every control route, its screen, status codes and the rules every route follows               | [below](#common-simulator-control-api)                 |
| which test run a request lands in, route aliases, why a request landed there, what to point an app at | [test-runs.md](test-runs.md)                    |
| accounts, the keys each provider reads, secret fields, retry plans, the pinned clock          | [configuration.md](configuration.md)                   |
| seeding stored instruments, personas                                                          | [fixtures-and-personas.md](fixtures-and-personas.md)   |
| scenario rules, stories, presets, comparing and copying rules                                 | [scenarios.md](scenarios.md)                           |
| object ids, `relatedObjects`, the state read and balances, payer-page completion, follow-ups, the payment screens | [payment-objects.md](payment-objects.md) |
| audit trail rows, the payment timeline, the idempotency inspector                             | [audit-trail.md](audit-trail.md)                       |
| sending, retrying and delivering callbacks, delivery states, what the callback lab can do     | [webhooks.md](webhooks.md)                             |
| exporting and importing a run, packaging one payment for a bug report                         | [bundles.md](bundles.md)                               |
| contract compatibility (smoke) checks and vendor samples                                      | [compatibility-checks.md](compatibility-checks.md)     |
| what an evidence label in a provider file means                                               | [below](#evidence-classes)                             |
| the normalized states every lifecycle reports                                                 | [below](#common-normalized-state-vocabulary)           |

## Provider Surfaces

Routes served, routes not built, published statuses never reached, settings and vendor deviations are in each provider's
contract.

| Provider    | Contract                                                       |
|-------------|----------------------------------------------------------------|
| `stripe`    | [providers/stripe/README.md](../providers/stripe/README.md)       |
| `grow`      | [providers/grow/README.md](../providers/grow/README.md)           |
| `autra`     | [providers/autra/README.md](../providers/autra/README.md)         |
| `azericard` | [providers/azericard/README.md](../providers/azericard/README.md) |
| `worldline` | [providers/worldline/README.md](../providers/worldline/README.md) |
| `tranzila`  | [providers/tranzila/README.md](../providers/tranzila/README.md)   |

## Common Simulator Control API

- Every control route lives under `/__simulator/{provider}`, apart from every provider route.
- Every call takes an optional `testRunId`. Without one it acts on `default`.
- No authentication: the simulator is reached only over a private network (`doc/ui/technical-ui-requirements.md`,
  "Security Model"). No read ever returns a provider credential or a webhook secret.
- Every feature is scoped by `testRunId`, needs no database access, and records every state-changing action in the
  audit. Exported JSON is stable enough to commit. Behaviour is deterministic.
- An invalid signature, a malformed payload or a dropped callback is always explicit: an account setting
  (`webhookSignature`, `azericard.callback-signature`) or a scenario rule (`TRANSPORT_FAULT`, `DELIVERY_DROPPED`), never
  a side effect.
- There is no read-only demo mode (`kernel/startup/SimulatorProperties.java` has no such switch): nothing disables a
  write and no provider API can be isolated. A demo run is filled with a persona, which writes a provider's presets and
  seeds a fixture in one press, or with an imported repro bundle, and no bundle carries a secret.

### Routes

All paths are under `/__simulator/{provider}`. The screen is the one `verifyClickableCapabilities` binds to the route,
and the build fails when a route has none. The screens carry the control API's coverage and no more. The rules a screen
follows are in `doc/ui/technical-ui-requirements.md`, "Screen Rules".

| Route                                                 | What it does                                                                                               | Screen                                          |
|-------------------------------------------------------|------------------------------------------------------------------------------------------------------------|-------------------------------------------------|
| `PUT /config`                                         | merge accounts, callback targets, route aliases and settings, and replace the clock ([configuration](configuration.md#put-config)) | `/ui/configuration/account`, `/ui/configuration/clock`, `/ui/configuration/route-alias`, `/ui/configuration/settings` |
| `GET /config/fields`                                  | every account field this provider declares, and for a field whose values are a closed set, each value with the sentence a form offers it under | `/ui/configuration/account` |
| `DELETE /config/accounts/{accountId}`                 | remove one account with its callback targets and provider row. `404` if the run has none                   | `/ui/configuration/account/remove`              |
| `DELETE /config/route-aliases?from=`                  | release one route alias. The only way to free its URL ([route aliases](test-runs.md#route-aliases))         | `/ui/configuration/route-alias/release`         |
| `POST /clock/advance`                                 | move a pinned clock forward by `advanceBy` ([clock](configuration.md#clock))                               | `/ui/configuration/clock/advance`               |
| `POST /reset`                                         | clear state, audit and queued callbacks of one run, or of all runs with `"scope": "ALL"`                   | `/ui/dashboard/reset` (one run only)            |
| `POST /fixtures/payment-methods`                      | seed a payment-method fixture ([fixtures](fixtures-and-personas.md#fixtures))                              | `/ui/payment-methods/seed`                      |
| `GET /fixtures/payment-methods`                       | list the run's fixtures                                                                                    | `/ui/payment-methods`                           |
| `DELETE /fixtures/payment-methods/{fixtureId}`        | remove a fixture and the provider's row for it                                                             | `/ui/payment-methods/remove`                    |
| `POST /scenarios`                                     | write one scenario rule ([scenario rules](scenarios.md#scenario-rules))                                    | `/ui/scenarios/write`                           |
| `GET /scenarios`, `GET /scenarios/{scenarioId}`       | read the run's rules, all or one                                                                           | `/ui/scenarios`, `/ui/scenarios/diff`           |
| `DELETE /scenarios/{scenarioId}`                      | delete one rule                                                                                            | `/ui/scenarios/delete`                          |
| `POST /scenarios/presets/preview`                     | expand a preset into rules, writing nothing ([presets](scenarios.md#scenario-presets))                     | `/ui/scenarios/preset`                          |
| `POST /scenarios/presets`                             | expand a preset and write its rules, or refuse it naming what the provider lacks                           | `/ui/scenarios/preset`                          |
| `POST /scenarios/import`                              | write a rules document, all rules or none, as new rules. `422` for another provider's document, an empty one, or a refused rule | `/ui/scenarios/import`   |
| `GET /scenarios/{scenarioId}/diff`                    | compare two rules ([scenario diff](scenarios.md#scenario-diff))                                            | `/ui/scenarios/diff`                            |
| `POST /scenarios/{scenarioId}/copy`                   | write a new rule from one, with an `edit` map and a `clear` list                                           | `/ui/scenarios/diff/copy` (a prefilled form)    |
| `GET /personas`, `POST /personas/preview`, `POST /personas` | persona catalogue, preview and seeding ([seeded personas](fixtures-and-personas.md#seeded-personas)) | `/ui/personas`, `/ui/personas/seed`             |
| `GET /accounts/{accountId}/balance`                   | the balance the provider keeps for one account. `404` when it keeps none for it                            | `/ui/x/{provider}/{screen}`                     |
| `GET /accounts/{accountId}/setup`                     | the one-time setup of one account as the provider reads it: what it sets up, then each step in order with its `key`, title, `DONE` or `TO_DO`, a summary and rows of named facts. No fact carries a secret's value. `404` when the provider declares none or the run configures no such account | `/ui/x/{provider}/{screen}` |
| `POST /accounts/{accountId}/setup/{step}`             | perform the step of one account's one-time setup that the read names by `key`, with an optional JSON object of string fields the provider judges. `200` answers the setup as read after it. The provider's refusal is `422` in its own words. `404` when the provider declares no setup, the run configures no such account or the setup has no such step. `400` for a test-run id, account or step that cannot be read, or a field whose value is null, an object or an array. A number or boolean reaches the provider as its text. The trail records the names of the fields, never their values | `/ui/accounts/setup` |
| `POST /hosted/{providerObjectId}/complete`            | complete a payer's page as the payer would ([hosted completion](payment-objects.md#hosted-completion))     | `/ui/objects/complete`                          |
| `POST /objects/{providerObjectId}/follow-ups/{name}`  | perform a provider-side step the object offers now ([follow-ups](payment-objects.md#follow-ups))           | `/ui/objects/follow-up`                         |
| `POST /webhooks`                                      | `SEND` a callback now or after `delayMs`, or `RETRY` a delivery ([webhook control](webhooks.md#webhook-control)) | `/ui/webhooks/send`, `/ui/webhooks/retry` |
| `POST /webhooks/deliver-due`                          | attempt every delivery of the run that is due on its clock                                                 | `/ui/webhooks/deliver-due`                      |
| `GET /webhooks`                                       | every delivery of the run, with its full attempt ledger                                                    | `/ui/webhooks`                                  |
| `GET /state/{providerObjectId}`                       | one object's state, addressed by any id it answers to ([state response rules](payment-objects.md#state-response-rules)) | `/ui/objects`                      |
| `GET /objects?after=&limit=`                          | every object of the run, newest first                                                                      | `/ui/objects`                                   |
| `GET /audit?auditId=&accountId=&origin=&direction=&method=&status=&providerObjectId=&scenarioId=&from=&until=&after=&limit=` | the sanitized trail, oldest first ([audit trail](audit-trail.md#audit-trail)) | `/ui/audit` |
| `GET /idempotency?after=&limit=`                      | keyed exchanges: first request, replays, conflicts ([idempotency inspector](audit-trail.md#idempotency-inspector)) | `/ui/idempotency`                    |
| `GET /address`                                        | `publicBaseUrl`, `apiBasePath`, `providerBaseUrl`, `testRunHeader`, `testRunId`, and how a request names its account ([connect my app](test-runs.md#connect-my-app)) | `/ui/pairing` |
| `GET /operations`                                     | every operation, with the `match.*` it carries, `storiesKeyedOn`, `itsFlowKeyMayBeReplaced`, `reportsAProcessingState`, `failsWith` | `/ui`                          |
| `GET /originations?accountId=&startedAs=`                | every way this provider declares a payment may be started: each way's label, what it leaves behind, what the payer does next and the payer page this simulator serves for it, and each field's key, label, sentence, whether it is required and the query parameter a value is sent in. Beside the ways: the accounts this run configures and the fields the simulator fills in itself, each with the provider's own words for where its value comes from. With an account and a way named, a field also carries the values this test run has already produced for it | `/ui/objects/new` |
| `POST /originations?accountId=&startedAs=&field=`        | start one payment. Each value is one `field` parameter spelling `key=value`. `201` carries the `providerObjectId` and the provider's own words for what exists now, and the rule that decided it when one did. The provider's own refusal is `422` in its own words, and a rule that answered instead of the provider is `422` naming it. The core refuses only a missing required field, a key no way declares, a callback target this run does not configure and an `accountId` no row can carry | `/ui/objects/start` |
| `GET /reads?accountId=&readNamed=`                    | every read this provider publishes: the question each answers, what an empty answer would mean, and each field's key, label, sentence, whether it is required and the query parameter a value is sent in. With an account and a read named, each field also carries the values this test run has already produced for it. A provider that publishes none answers `200` saying what it has instead | `/ui/reads` |
| `GET /reads/answer?accountId=&readNamed=&field=`      | perform one read. Each value is one `field` parameter spelling `key=value`. Answers the rows the provider answered, each fact under the name the provider gave it as one of a value, no value at all, the members under it or the elements under it, plus what it answered about the query. Nothing found is `200` with no row and what the provider says that means; the provider's own refusal is `422` in its own words | `/ui/reads/ask` |
| `GET /run-bundle`, `POST /run-bundle/import`          | export and import a run's setup ([run bundle](bundles.md#run-bundle))                                      | `/ui/run-bundle`                                |
| `GET /repro-bundle?key=`, `POST /repro-bundle/import` | package one payment for a bug report, and import its setup half ([repro bundle](bundles.md#repro-bundle))  | `/ui/repro-bundle`                              |

Screens with no control route: `/ui/timeline` ([payment timeline](audit-trail.md#payment-timeline)),
`/ui/correlation` ([correlation inspector](test-runs.md#correlation-inspector)) and `/ui/smoke`
([compatibility checks](compatibility-checks.md)). The bar shows the provider and the test run on every screen.

### Rules for Every Route

- A list read (`objects`, `webhooks`, `audit`, `GET` fixtures and scenarios) answers a bare JSON array.
- `objects` and `audit` page by `after` (the last object id or trail row seen) and `limit` (default `100`, `1` to
  `500`). `idempotency` defaults to `50`. A cursor the run no longer holds, or an empty `?after=`, is `404`.
- An unknown provider is `404`. A malformed `testRunId` is `400`.
- Status codes: `200` read or update, `201` created, `400` malformed request, `404` unknown provider, run or object,
  `409` conflict, `422` valid JSON the provider cannot apply.
- A body a reader of this API could not parse is `400` carrying `message`, the `properties` the reading stopped at
  where it named one, and nothing of what the body said. Where it named none the answer is `message` alone. It leaves
  one row, under the run the query named where the route it was heading to reads its run there (of the routes carrying
  a body only `POST .../scenarios/{scenarioId}/copy` does), and under `UNKNOWN` otherwise, because nothing read a run
  out of the body.
- A `Content-Type` no route of this API reads is `415` in Spring Boot's own `{"timestamp","status","error","path"}` and
  leaves no row: no reader of this API was chosen, so nothing of the body was read and this simulator decided nothing.
  An address this API does not serve and a method one of its addresses does not answer are answered the same way
  ("Every shape this application publishes when nothing answered the request" in `doc/design-constraints/README.md`).
- A refused configure, run-bundle or repro-bundle import, fixture seed or persona seed changes nothing: each writes in
  one transaction.
- A value another request claims between a call's check and its write is `409` and nothing of the call is kept. A
  refusal the dry run decides stays `422`.

NUL (`%00`) handling:

- A NUL in a path segment never reaches a route: the servlet container answers its own HTML `400` first. The rules
  below are for values in a query, a body or a screen form.
- An `accountId` holding a NUL or longer than 128 code points is `400` on a read and a payment start, and on their
  screens. No account could be configured under it, so the row recording the refusal names no account
  (`TheAccountARowNames`). A removal naming one is answered as one naming an account the run does not configure.
- A `providerObjectId` holding a NUL names no object. A lookup, an action and a follow-up are answered as for an object
  nobody created. A screen completion is turned away with the core's "this test run holds no object of this provider
  under that providerObjectId", and a callback send is `404` in the core's words, where an unknown id gets the
  provider's. The trail row recording such a refusal names no object.
- An `after` cursor holding a NUL is a cursor the run does not hold.
- A `reuseEventId` holding a NUL is `400`. The provider sends it as the event's own id, and no row can hold one.
- A webhook delivery id holding a NUL finds no delivery, so a retry naming one is `404`.
- A setup step or field name holding a NUL reaches the provider, which judges it. The trail row keeps both as written,
  in its JSON text body.
- Configuration, fixture, scenario and audit-filter values: see [PUT /config](configuration.md#put-config),
  [fixtures](fixtures-and-personas.md#fixtures), [scenario rules](scenarios.md#scenario-rules) and
  [audit trail](audit-trail.md#audit-trail).

## Evidence Classes

Every vendor sample, and every statement in a provider file, names its class:

- **published rule**: prose or a table on the provider's documentation,
- **published example**: a saved example on a provider page or in the provider's official collection,
- **live probe**: observed against the provider. Re-confirm with sandbox credentials before relying on it,
- **simulator contract**: the control API's own samples, under `vendor-samples/simulator/`. Refused in any provider
  manifest.

Provider files also mark an **inference** (read off the wording) and a **simulator decision** (a choice with no vendor
source), and may name two classes no vendor sample can carry (`kernel/smoke/EvidenceClass` admits only the four above):

- **vendor script**: the provider's own published JavaScript, read for its public API and wire shapes,
- **vendor correspondence**: the provider's written answer to a merchant, not published. The weakest class.

Where a provider's rule and example disagree, the file records both.

## Common Normalized State Vocabulary

| State                | Meaning                                                              |
|----------------------|----------------------------------------------------------------------|
| `NOT_INITIALIZED`    | exists, authorization not completed                                  |
| `READY_FOR_CAPTURE`  | funds held and capturable                                            |
| `PARTIALLY_CAPTURED` | part captured, the rest still capturable                             |
| `PROCESSING`         | accepted, outcome pending                                            |
| `SUCCEEDED`          | captured, or a payment method registered                             |
| `PARTIALLY_REFUNDED` | captured funds partly returned                                       |
| `REFUNDED`           | captured funds fully returned                                        |
| `FAILED`             | final failure                                                        |
| `CANCELLED`          | voided or cancelled                                                  |
| `UNKNOWN`            | cannot be reconciled automatically                                   |

- Every object with a lifecycle carries one, beside its native status. Refunds and other operations carry their own.
- A partly refunded payment is a `PARTIALLY_REFUNDED` payment plus a `SUCCEEDED` refund.
- A payment's status is derived from its operation list ([state response rules](payment-objects.md#state-response-rules)).
- A `RELEASE` operation reduces an authorization's capturable remainder without adding captured or refunded money.
