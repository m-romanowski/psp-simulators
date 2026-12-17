# State, Test Runs and Scenarios

## State Model

Durable state is kept for:

- provider accounts and merchant configurations; test runs; customers and owners;
- payment method fixtures and provider-native tokens; hosted card and tokenization sessions;
- payment intents, processes and orders; authorizations and holds; captures and completions; cancellations, reversals
  and refunds; provider-native status lookup records; scheduled state transitions;
- webhook subscriptions, jobs and delivery attempts; the sanitized request and response audit.

Every object carries its simulator id, provider, test run, account, provider-native id or token, normalized status,
native status, amounts as exact lexical strings with their currency, the operation list its balances are derived from,
the consuming application's correlation fields, created and updated timestamps, and its `origin`.

No object and no rendered payload carries `retryWithAnotherSource` (whether a cardholder may retry with a different
payment source, which differs from the same operation being retryable) (`ProviderObjectState`, `ControlPayloads`). What
a decline says about retrying is read from the provider's own vocabulary, recorded in each provider's doc.

## Test Run Isolation

- `testRunId` is optional. A request without one uses `default`.
- The UI lets a tester choose the active test run.
- Fixtures, scenarios, objects, audit and webhook jobs are scoped to a test run. Resetting one run leaves the others
  untouched, and runs never affect each other.
- Manual testing uses a named run, such as `manual-{tester}-{date}`. A CI test creates a unique run id and resets it
  before it starts.

## Scenario Model

A scenario is a deterministic rule deciding how a provider request is answered, or how state moves on asynchronously.

- It carries its provider and test run, and matches on account, order, object id, customer, payment method id, amount,
  currency, operation, event type and an explicit header (`DeclaredMatch`, `ScenarioGrammar.matchOf`).
- A payment method is matched by `match.paymentMethodId` alone. A card token and a masked fixture card alias are no
  match facts.
- Its action is one of `FIXED_SUCCESS`, `TERMINAL_FAILURE`, `TRANSPORT_FAULT`, `TRANSPORT_FAULT_INSTEAD_OF_OPERATION`,
  `PROCESSING_THEN_TERMINAL`, `DELIVERY_DELAYED`, `DELIVERY_DUPLICATED` and `DELIVERY_DROPPED`
  (`ScenarioGrammar.theDeclarableActionTypes`). What each does: [Scenario rules](../core/README.md#scenario-rules).
- A validation or configuration error, an invalid credential or signature, and a duplicate or idempotency conflict come
  only from a request that really is invalid, never from a rule.

## E2E Modes and Data Retention

- **Automated tests** use the provider APIs and the control API, with no manual step. Every scenario can be reproduced
  from control-API JSON. Cleanup is deterministic. Callback timing is controlled without long sleeps. Idempotent replay
  and lost-response scenarios can be tested.
- **Live manual testing**: a client drives a hosted session and a tester finishes it in the UI. No screen polls, so a
  new session appears on the next load of `/ui/objects`. The tester needs no database ids. The UI shows enough native
  ids to match the client's logs, and shows exactly what the completion will produce. Ambiguous correlation is flagged
  `UNKNOWN` and needs an explicit choice.
- **Retention**: data is kept until an explicit reset, of one run or of all runs. Audit records are redacted. The UI
  shows data age and object counts. Fixtures and scenarios export and import as JSON.
