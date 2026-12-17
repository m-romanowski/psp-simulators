# Accounts and Transactions

How a provider's account configuration is parsed, stored and reset, and what the core owns in it.

## Ownership

A provider owns its account schema. The core owns the identity, the transaction and the refusal.

- A provider stores its configuration in its own table, with typed columns and check constraints. The core's row holds
  only the identity and the test run. There is no untyped map in a core column. Each closed-set setting
  (`GrowAcknowledgementMode`, `GrowSettlementCeiling`, `AzericardDuplicateCode`, and so on) is a check constraint.
- The kernel names no provider class. Parsed configuration crosses the boundary as a kernel-declared type.
- Credentials are matched by a query on the provider's indexed columns, not by scanning bindings.
- `WebhookTarget` carries only the account identity and the URL. Signing material stays in the provider's table.

## Account identity is a label the caller chooses

The core keys an account by an opaque label, unique per provider and test run, not by a merchant id. It uses the label
only to key rows, echo the configured list, and name a webhook target's account. A provider with a merchant id maps it
to the label in its own table.

- Azericard carries `TERMINAL`, not a merchant (`doc/providers/azericard/README.md`, "Shared Fields").
- Grow carries `userId`/`pageCode` (`doc/providers/grow/README.md`, "Authentication and Transport").
- Worldline's `{merchantId}` path value is mapped by Worldline itself.
- Test-run resolution by credential never reads the label (`doc/core/README.md`, "Common Simulator Control API").

## Refused before anything is written

- `SimulatorProvider.parse` returns a `ProviderConfigurationPlan` holding the write, the keys read, and the longest
  story key each account could spell. `ProviderConfigurationPlan.store` is the only way to the write.
- The core refuses a configured value holding a NUL before `parse` runs, and unknown keys and unstorable story keys
  before `store` runs, so a rejected configuration leaves the existing accounts alone.
- Only the provider can spell its story key, so it answers with the longest key a value could produce, not with a list
  of fields. That check is a diagnostic, not the defence: `StoryKey` refuses an unstorable key wherever one arrives
  (non-blank, bounded, no NUL, no unpaired surrogate, a leading space name; see
  [scenarios-and-faults.md](scenarios-and-faults.md#story-keys)).

## Configuring is one transaction, opened explicitly

- The core's identity rows and the provider's rows are written in one transaction. The core opens it in code, so the
  class stays `final`, and calls the provider once to store its rows inside it. Provider stores join that transaction
  through default propagation, a single `DataSource` and the same thread.
- The call **merges by account identity**. A named account is created or replaced whole, its callback targets with it.
  An unnamed account is left alone. An empty `accounts` changes nothing.
- One request naming the same account id twice is refused whole. The simulator never picks a winner.
- A credential already held by an account the call leaves in place is refused by the provider, which names the
  property. The per-run unique index is the defence, and the check is the diagnostic.
- Outside the transaction: the test-run register is written **before** the provider applies the configuration, so a
  refused configuration has still named a run. The clock change is applied before the provider can refuse, and is not
  part of the transaction either.

## A reset of a run is one transaction

- The control API's reset of one provider, and the dashboard's reset and forget of every provider of a run, run in one
  unit of work (`kernel/spi/RunResets.java`). A provider whose reset fails midway leaves the run as it was, and no
  reader sees a half-emptied run. Every provider's reset writes only through the shared `DataSource`.
- Lock order is the one a request takes: the unit first holds the run's scenario story rows of every provider it resets
  (`ScenarioRules.holdForAReset`), then lets each provider delete its objects. A request moves a story before it writes
  the objects that story decides, so the other order could deadlock the two.
- A held response of the run is abandoned only once that unit commits (`ScheduledDeliveries`), so a reset that rolls
  back answers no waiting client as reset.
- The reset is atomic, a two-statement read is not: a reader that reads one object and then another can see one before
  a reset and the other after it.
