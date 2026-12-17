# Idempotency

How duplicates are handled, and how the kernel records a request made under a key.

## Duplicate handling is provider code

Idempotency is not a shared header interceptor: the key, its storage and its outcome differ by provider. Example: Stripe
refuses a differing payload under one `Idempotency-Key`
([stripe, Authentication and Version Errors](../providers/stripe/errors.md#authentication-and-version-errors)), while
Worldline replays it ([worldline, Idempotency](../providers/worldline/authentication-and-transport.md#idempotency)).
Each provider's keys are in its own contract. The roles are in
[Idempotency Inspector](../core/audit-trail.md#idempotency-inspector).

## The kernel records a keyed exchange

A provider never inserts a keyed exchange itself. It hands `KeyedExchangeLog` a `KeyedObservation`: the request it
fingerprints, a `KeyedOutcome` (it ran the operation, or it refused or replayed) and the fields of its answer. It never
hands a fingerprint, a verdict of a request that ran, or a body text, so no provider can number, judge or redact an
exchange on its own.

### Numbering

- A row takes the next free `seq` under its key and is inserted with `on conflict (<primary key>) do nothing`.
  `SequencedTable` writes that statement, so the conflict target is always the whole primary key and any other violated
  constraint still fails the request.
- A row that lost its number is inserted again, up to `SequencedRows.ATTEMPTS` times, and then the request fails.
- Autra's payment timeline is numbered by the same helper.

### Verdict

- The insert decides the verdict of a request that ran the operation, from the rows it follows: a first request only
  where no request that ran precedes it, otherwise the repeat its key's role names (`KeyRole.aRepeatThatRanTheOperation`).
  A read separate from the insert would let concurrent requests all read "first".

| Key role                      | A repeat that ran the operation              |
|-------------------------------|----------------------------------------------|
| duplicate-detection key       | `REPEAT_ADMITTED`                            |
| correlation key               | `CORRELATED_RETRY`                           |
| true idempotency key          | `FIRST_REQUEST` (the provider forgot the key) |
| current-state idempotency key | `FIRST_REQUEST` (the provider forgot the key) |

- A request that ran nothing keeps the verdict its outcome names, whatever the role (`KeyedOutcome`):

| Outcome                            | Verdict                          |
|------------------------------------|----------------------------------|
| `REFUSED_AS_A_DUPLICATE`           | `DUPLICATE_KEY_REFUSAL`          |
| `REPLAYED`                         | `TRUE_IDEMPOTENT_REPLAY`         |
| `ANSWERED_THE_OBJECT_AS_IT_STANDS` | `OBJECT_ANSWERED_AS_IT_STANDS`   |
| `REFUSED_AS_A_CONFLICT`            | `CONFLICTING_PAYLOAD`            |
| `REFUSED_WHILE_THE_KEY_WAS_HELD`   | `REFUSED_WHILE_THE_KEY_WAS_HELD` |

- Only `FIRST_REQUEST`, `REPEAT_ADMITTED` and `CORRELATED_RETRY` count as having run the operation.
- A key value is scoped to what the provider's duplicate rule scopes. Azericard's `ORDER` value is the UTC day of the
  trace a request holds, a space, and the trace: a trace reused on another day is a first request, and a payer page paid
  on a later day is recorded under the day its trace was held. A screen asked for the value a client sent finds the
  scoped value that ends in it (`KeyedExchange.isKeyedBy`).

### Role

- A request is read under the `DeclaredKey` of its key name that covers its operation. A declaration naming no
  operation covers every operation. Two declarations of one name covering one operation are refused when the provider is
  built.
- `KeyedExchangeLog` refuses to record a request under a key declared per operation unless its scope's `operation` is
  that operation, so one exchange never holds requests of two declarations and a read never meets one.
- Reason: one key name can mean different repeat behaviour on different endpoints, as Autra's `idempotencyKey` does.

### Order

- Rows are numbered in the order they are recorded. A refusal keeps its verdict wherever it lands, so a duplicate
  refusal may precede the request that ran: azericard's payer page claims a trace and records nothing under it, and a
  claim is visible to a duplicate before its claimant records.
- A replay and a conflict answer from a stored answer, and stripe and worldline record the request that ran before
  storing its answer. When that record fails, the key is still completed, so a later replay or conflict has no recorded
  request before it. `KeyedExchange` names that state (`THE_REQUEST_THAT_RAN_WAS_NOT_RECORDED`) and every surface shows
  the key with it. A repeat answered with its object as it stands is named the same way. Such an exchange gives no
  operation and no fingerprint, because the ones it holds belong to a later request.
- `KeyedExchange` refuses only an exchange whose earliest request that ran is not a first request, which the insert
  cannot produce.

### Body

- The stored body is the answer's fields after the provider's `ProviderKeyMechanisms.withholding` (the redaction its
  `OUTBOUND_RESPONSE` rows apply), written as JSON of each field to its values. Its `content_type` is
  `application/json`, which describes that JSON and not the wire.
- `EveryKeyedExchangeIsWithheldTest` reads every module's `SENSITIVE_RESPONSE_FIELDS` and fails when that module's
  withholding keeps any of them.
- A row with `answer_kept` false carries no status, content type or body, and the screens say its answer was given and
  not kept rather than that nothing was answered. Every row recorded before V86 is such a row.

### Completion

Stripe and worldline complete a claimed key with its answer even when recording its exchange fails, so a retry is
replayed rather than refused as still running. A completion that fails too is kept as suppressed on the recording
failure, which is the one thrown.

### Fingerprint

- `RequestFingerprint` is HMAC-SHA256 keyed with the run's `FingerprintKey`: 256 bits from `IdGenerator`, minted on first
  use and kept in `simulator_fingerprint_key` whether or not the run is registered. Minting it registers no run: a run
  forgotten while its accounts or route aliases stay configured still receives requests, and a retry of one must
  fingerprint as the first did.
- Forgetting a run removes its key. A provider reset keeps it, because the other providers of the run still compare
  against it.
- The key is never displayed, exported or logged, so a fingerprint compares two requests of one run and can be checked
  against no guessed input. Reason: an unkeyed digest of a card number, a CVV or an account secret is a dictionary
  oracle.
- A fingerprint stored before V86 is rehashed with a salt V86 discards: equal ones stay equal and none can be
  recomputed, but none matches a newer one, so a repeat of a key claimed before V86 compares as different parameters.
