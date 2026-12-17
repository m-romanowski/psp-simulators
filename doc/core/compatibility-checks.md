# Contract Compatibility Checks

Checks that drive each provider's routes and compare the answers with saved vendor samples. `GET /ui/smoke` shows the
last run and `POST /ui/smoke/run` runs the checks. No control route starts them.

## What a check may send

- Each check drives this simulator's own provider routes over HTTP in test run `smoke`, which it resets first.
- A check's route, the address before `?`, must be canonical, with no `;`, `//`, `.` or `..` segment, or `%2e`, and no
  `%` in its first segment. No `#` or `\` may appear anywhere in the address. A route under `/__simulator` is a control
  route. A route equal to or under `/ui` or `/actuator`, and `/` itself, is refused. Every other route is sent as a
  provider route.
- Every request carries `X-Simulator-Test-Run-Id: smoke`. A control route also gets `testRunId=smoke` in its query and
  as a member of its body, which must be a JSON object, or absent on `GET` and `DELETE`.
- A field whose name contains `testrunid` in any case is refused in a query, in a form body and at any depth of a control
  body. The one exception is exactly `testRunId=smoke`, such as a payer page's, in a provider route's query or form
  body. Query and form fields are form-decoded first. A member named `scope` in any case, at any depth of a control
  body, is refused unless it is the string `TEST_RUN`.
- A check sends at most one `Content-Type`, no charset other than UTF-8 and no multipart body. Other provider bodies are
  sent as written. A provider API route finds its run from the header, and a payer page from the object it names, such
  as a session, link, page or track id, or from its query.
- The namespace judges what a check sends, not where this simulator later delivers, so a check must not name this
  simulator's own address as a webhook or callback URL.
- After each check, the run removes every account it configured in `smoke`, so no credential outlives the check.
  A check whose objects would keep an account from being removed resets `smoke` and returns its clock to the host
  clock before it ends.

## Samples and results

- Every expected value comes from a vendor sample under `src/main/resources/vendor-samples/<provider>/`, declared in
  `samples.json` with its [evidence class](README.md#evidence-classes) and source. The control API's own samples are
  under `simulator/`.
- A malformed manifest or a value a check reads that its sample lacks stops the application at startup.
- A failure names the provider, operation, field and sample, never the observed value.
- A check with no vendor sample is reported as not applying. A provider with no checks is shown as uncovered.

Coverage gaps: fixture and scenario creation is checked only through Grow and Stripe. Azericard and Autra have no retry
or idempotency check. Grow's idempotency check is missing, because it needs a `cardToken`, which only a merchant callback
carries.
