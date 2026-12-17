# Test Runs and Connecting an App

Which test run a provider request lands in, how an application's absolute vendor URLs reach the simulator, and the
screens that show both.

## Test-run resolution

A provider request is assigned to a test run in this order:

1. the `X-Simulator-Test-Run-Id` header,
2. a route alias bound for one run,
3. the account credential the request carries,
4. correlation with an existing object, which never decides here: every provider's `resolve` offers an
   `ACCOUNT_CREDENTIALS` candidate and none offers an `OBJECT_CORRELATION` one
   (`TestRunResolutionRule.OBJECT_CORRELATION`),
5. otherwise `default`.

- A run exists only once a call naming it has succeeded. `default` always exists.
- Fixtures, scenarios, objects, audit and webhook jobs are scoped to a run. Runs never affect each other.
- Manual testing uses a named run, such as `manual-{tester}-{date}`. A CI test creates a unique run id and resets it
  before it starts.
- A header naming a run that does not exist is refused. It does not fall through to credentials.
- A header-routed request is still authenticated against that run's accounts. Its clock and its audit rows are that
  run's even when it is refused.
- Two runs holding the same credential make a request without the header ambiguous. It is refused and recorded under
  `UNKNOWN`, which no run may be named.
- Routing is not permissive authentication. The two are separate settings.

Hosted payer pages:

- A hosted payer page that found its session, page, challenge or charge is recorded under that object's run with
  `OBJECT_CORRELATION`, and is not resolved by the order above. The object decided its run
  (`kernel/testrun/WhereAPayerPageIsRecorded.java`; Tranzila builds it in `TranzilaDirectNg` and
  `TranzilaHostedFields`).
- A hosted payer page request whose object no run holds is recorded by the route that refused it, with no rule, as
  an inbound and an outbound row at its path, with the same redaction as a found page. It is recorded under the run its
  `testRunId` query parameter names, and under `UNKNOWN` when the query names none, or names one no row may hold. The
  header, then the query, are read; a run named only in a form body is ignored (`kernel/routing/TheRunARequestNames.java`,
  `kernel/http/WhoeverWasAsked.java`). A route whose published parameters include `testRunId` reads it as
  that parameter, because the run is part of the object's address there. A verb that records nothing for a found page
  records nothing here either.
- A hosted payer page request whose object a reset removes while it is answered is recorded under the object's run
  with `OBJECT_CORRELATION`, `404` naming no object, as the request for an object no run holds is answered.
- A `GET` that shows a hosted payer page, found or not, is not recorded, because it changes nothing, as a `GET` of a
  screen is not ([audit trail](audit-trail.md#audit-trail)). A `GET` that opens a page, such as tranzila's
  `iframenew.php`, is a provider request and is recorded.

## Route aliases

- `from` is the absolute `http` or `https` URL the application calls. `to` is a path of this simulator.
- Matched on host (from `X-Forwarded-Host`, else `Host`, without port, case-insensitive) and the whole path, exactly.
  The scheme is not matched.
- `from` is unique across the simulator. A second claim is `422` naming the run that holds it, or `409` naming
  `routeAliases[i].from` when it is claimed between the check and the write.
- Refused: a `from` with no path, user info, query or fragment, or longer than 512 characters of host and path. A `to`
  that is not a path, carries a query or fragment, points into `/__simulator`, `/ui` or `/actuator`, or is longer than
  512 characters.
- A `to` no route answers is accepted and answers `404` when called.
- An alias resolves requests only for the provider it was configured under.
- Aliases merge on `PUT /config` ([configuration](configuration.md#put-config)). Removing an account leaves the run's
  aliases bound. Release (`DELETE /config/route-aliases?from=`) is `200` with the remaining aliases, `404` if the run
  holds no such URL, `400` when `from` names nothing or is not a URL.

## Correlation Inspector

`/ui/correlation` explains why a request landed in a test run. It reads the audit trail. Each ambiguous field links to
the objects that carry it. That run is read on this
screen and on `/ui/audit`, which holds its whole trail, requests and answers; each screen links the other.

Not supported: only the selected `testRunId`, the resolution rule and the matched object ids are recorded. The matched
account, the owner, the scenario's priority and the rules it beat, the unmatched fields, and the candidates of an
ambiguity are reconstructed from the run's current state, or are not shown. The screen can explain a decision but not
help repair one.

## Connect my app

`/ui/pairing` shows, for one provider and one run: the public base URL, the provider's base URL, the `testRunId` and
its header, the account ids, their callback URLs, the run's route aliases, and per account a table of its settings:
the value of a plain field, where to set a secret from, and fields withheld or not configured
(`templates/pairing.html`).
`GET /__simulator/{provider}/address` returns the same address.

- A provider's base URL is this simulator's host plus the provider's own path.
- Each provider declares its own snippet settings and one sentence on how a request names its account.
- The table prints only fields the provider declares plain. Secrets are named, never printed.
- The pairing payload, printed as text, is the screen's own URL, carrying provider and run.
- It links to `/ui/audit` filtered to provider traffic.

Not supported: a drawn QR code, a copyable snippet block, editing an alias here (that
is done in `/ui/configuration`), and a merchant id separate from the account id.
