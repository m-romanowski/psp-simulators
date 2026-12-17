# Configuration

What `PUT /__simulator/{provider}/config` writes: accounts, callback targets, route aliases, run-wide settings and the
clock. Route aliases are in [test-runs.md](test-runs.md#route-aliases).

## PUT /config

- `accounts[]`: `accountId` is a caller-chosen label, trimmed at both ends, case kept. It holds no NUL and at most 128
  code points, the width of every account column, or it is `400`. So does a webhook target's `accountId`
  (`TheAccountARowNames`). `configuration` is a flat map of strings the provider owns. An unknown key is `422` naming
  `accounts[i].configuration.<key>`. So is a value holding a NUL, refused before the provider reads it, because
  PostgreSQL text cannot hold one. A webhook target's `url` holding a NUL is `400`.
- Accounts, callback targets, route aliases and settings **merge**: named ones are created or replaced, others are left
  alone. A payload naming one account twice is refused.
- The `clock` block **replaces**: `"clock": {}` returns the run to the host clock, and no `clock` block leaves it alone.
- A webhook target names an `accountId` and a URL, and carries no signing material.
- Reset never touches configuration.
- A refused call configures nothing: the clock, the run, accounts, targets, aliases and settings are written in one
  transaction, after the refusal is decided.

## Account Keys

- Each provider declares its own account keys. `GET /config/fields` publishes each with its sentence, whether it is
  required and, for a closed set, each value.
- A provider may require a key to be unique in the run (for example grow `userId`): no two accounts of one run may then
  name the same value.
- A secret field is never carried by a read, a screen or a bundle (for example worldline `apiSecret`).
- Each provider's keys, values and defaults are in its contract, under "Account Settings".

## Provider settings

`settings` holds run-wide knobs. The only key is `webhook.retryPlan`: comma-separated ISO-8601 durations, one per
attempt, none negative, at most 20.

- A provider either declares `webhook.retryPlan` with its own default plan (for example grow
  `PT0S,PT1S,PT5S,PT30S,PT2M,PT5M`), or does not declare it: setting it is then `422`, and its deliveries follow
  `simulator.webhook.retry-delays` ([its default and startup rules](../../README.md#run-the-application)). Which
  providers declare one, and their plans, are in each provider's contract.
- A key the provider does not declare is `422` naming the key. A bad value is refused by position, as in
  `settings.webhook.retryPlan[1]`.
- `/ui/configuration` offers one field per setting the chosen provider declares, and submits it to
  `POST /ui/configuration/settings`, which writes what `PUT /config` writes and refuses what it refuses. A field handed
  back unchanged, carrying the default of a setting the run has not set, writes nothing. Emptying a field is refused,
  like `PUT /config` with an empty value: nothing returns a setting to the provider's default but typing it.
- Settings merge. No route removes one. Reset leaves them.
- A delivery keeps the plan it was scheduled with.

## Clock

The clock belongs to the run, not to a provider, so it moves every provider in that run. Scheduled deliveries and
provider signatures use it. `/ui/configuration` shows the run's effective clock.

- Pin it with `clock.fixedNow` on `PUT /config`.
- `POST /clock/advance` takes `advanceBy` and answers `advancedBy`, `movedFrom` and `now`. Every jump is audited.
- An unpinned run cannot be advanced: `409`, naming `clock.fixedNow`.
- `advanceBy` must be positive: `400`.
- Advances accumulate.
- Every deadline is compared with the run's clock when the object is next read or used. Nothing expires an object
  directly. To expire a session, a hold or a token, make a callback due, or advance the retry queue: pin the clock,
  create the object, then advance past its deadline. There is no separate expiry control.
- `clock.timezone` and `clock.maxSkewSeconds` are accepted by the schema and read by nothing. Only `fixedNow` has an
  effect (`kernel/clock/DeclaredClock.java`).
