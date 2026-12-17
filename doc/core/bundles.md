# Run and Repro Bundles

Exporting and importing one provider's setup for one test run, and packaging one payment for a bug report. Schemas are
in the OpenAPI document.

## Run bundle

`GET /__simulator/{provider}/run-bundle`, `POST .../run-bundle/import`, screen `/ui/run-bundle`.

A run bundle is one provider's setup for one test run: accounts, callback targets, route aliases, settings, clock,
fixtures and scenario rules.

- Not carried: objects and payments (drive them again), callback jobs, the audit (use the [repro bundle](#repro-bundle)),
  and a transition queue (a delayed rule travels as a rule).
- `compatibility` lists the account fields, payment-method fields, settings and action types the bundle was written
  against. Import accepts it when every term is still declared, and refuses naming the term that moved. There is no
  version number.
- `accounts[].configuration` carries only plain fields. `secretsItDoesNotCarry` names the withheld ones, never their
  values.
- `clock` is `{"fixedNow": ...}`, `{"fixedNow": null}` for a host clock, or `null`.
- `fixtures[].triggersRuleAt` names a rule by its position in the bundle. Import rewrites it to the new rule id.
- `scenarios` has the shape of `POST .../scenarios/presets/preview`, with `preset` `null`.
- A run with a `match.header` rule cannot be exported: `422` naming `scenarios.match.header.<name>`.

Import (body `testRunId`, `dryRun`, `bundle`, `secrets`):

- `testRunId` defaults to the bundle's run.
- `secrets` is keyed by account and field, may name only declared secret fields, and is never echoed, audited or
  exported.
- A bundle carrying a secret or an undeclared key is refused before anything is written.
- A dry run and a real import return the same record, differing only in `applied`.
- Each entry has a `kind` (`clock`, `account`, `webhookTarget`, `routeAlias`, `setting`, `scenarioRule`, `fixture`)
  and a `verdict`: `CREATED`, `UPDATED` or `SKIPPED`. A rule is always `CREATED`.
- `201` applied, `200` dry run, `400` no bundle, `409` a value claimed between the check and the write, `422` a bundle
  this provider will not take.

## Repro bundle

`GET /__simulator/{provider}/repro-bundle?key=`, `POST .../repro-bundle/import`, screen `/ui/repro-bundle`.

- One payment is packaged by the id the provider answered with. Lookup by any other key is not supported.
- `setup` carries the run-bundle setup above and is what import writes. `evidence` never imports.
- `contents` is the manifest of both halves (`kernel/repro/ReproductionManifest.java`). `replayable` lists what `setup`
  carries (`accounts`, `webhookTargets`, `routeAliases`, `settings`, `clock`, `fixtures`, `scenarioRules`) and
  `readable` what `evidence` carries (`stateSnapshot`, `ledger`, `trail`, `providerExchanges`, `callbacks`,
  `callbackAttempts`), each entry with its count and why.
- Import keeps provider ids unless `remapProviderIds` is sent. An id collision is `409`, and a bad remap is `422`. A
  bundle with no setup half is `400`.
- The trail is capped at 4,000 rows (`evidence.trailTruncated`).

Not supported: signature verification of the carried bytes (the bundle carries no key), writing trail rows, callbacks or
payments on import, and keyed-request records.
