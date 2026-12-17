# Unanswered Requests

What answers a request that reaches no operation: an address a namespace does not serve, a method one of its addresses
does not answer, or a failure raised before or outside a route that nothing answered. The control API's own faults are
in [control-api-faults.md](control-api-faults.md).

"The status nothing else chose" is the status the container had already set when the mechanism was asked.

## Who is asked

- The core does two things and no more: it recognises which provider's namespace an address belongs to, and asks that
  provider. The provider decides the status, the media type, the field names and the bytes.
- An address no provider claims may belong to a surface of this simulator, which is asked the same way and decides the
  same things for itself. Modules are asked before surfaces.
- The split is `kernel/spi/ProviderWireRoutes.java` (the namespaces a module claims) and
  `kernel/spi/ProviderWireAnswer.java`. Namespaces match on segment boundaries, because stripe, autra and tranzila answer
  under `/v1`, and autra's `/tokenize` begins with azericard's `/token`.
- The `ProviderWireRoutes` constructor refuses a namespace that lies inside an address this simulator serves itself.
  That list is in one place, `kernel/ThisSimulatorsOwnAddresses.java` (`/__simulator`, `/ui`, `/actuator`), and the
  route alias grammar and the control surface read it from there. Reason: a module naming `/__simulator` as a wire
  namespace would be asked first and would hand a tester on the control API a vendor envelope.

## Nested and contested namespaces

- Two namespaces of different providers may cover one address, one inside the other: the deeper one answers it
  (`ProviderWireRoutes.theDeepestClaimOn`). Tranzila's `/v2/handshake/create` lies inside worldline's `/v2` and takes
  the addresses under it; every other address under `/v2` is worldline's.
- Two providers claiming one namespace at one depth are refused at application start
  (`ProviderWireRoutes.refuseTwoClaimingOneNamespace`), so no answer depends on the order the modules are listed in.
- An address no module's namespace covers is read through the paths above it, deepest first
  (`WhatAProviderAnswersOffItsRoutes.fromTheDeepestSegmentUp`). The root is never one of them: every namespace lies
  under `/`, and reading an address through it would take the screens.

| Paths above the address                                              | Who answers                                                                                                                                                                                                                                                                                                                                                                                    |
|----------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| exactly one provider publishes under one                             | that provider, as if the address were inside its namespace. No guess: every address of that provider is reached through that path, and no other provider publishes under it. The paths: `/api` (grow), `/tokenize` (autra), `/tranzila` (tranzila, above `/tranzila/report`, `/tranzila/directng`, `/tranzila/hf` and `/tranzila/3ds`), `/hostedtokenization`, `/hostedtokenization/tokenization` and `/hostedtokenization/tokenization/form` (worldline; the last because the published form path ends in a separator and the address without one is covered by nothing) |
| more than one provider publishes under it                            | the core, in this simulator's own voice (`WhatAProviderAnswersOffItsRoutes.thePathMoreThanOneProviderPublishesUnder`), at the status nothing else chose, naming the contested path, every provider publishing under it and the namespaces each answers under it. `/v1` is the only such path: autra publishes two namespaces under it, stripe seven and tranzila two (`/v1/transaction`, `/v1/transactions`). No provider is picked: a stripe envelope for an address autra could as easily have been meant by is indistinguishable from stripe's to every client that logs it |
| none, and this simulator answers the address itself                  | the answer it already had. `/ui` is claimed by no provider and keeps the page a screen's failure is drawn on; `/__simulator` and `/actuator` keep theirs; `/` is [the front door](#the-front-door)                                                                                                                                                                                                      |
| none, and no part of this simulator answers it                       | no body: [an address nobody claims](#an-address-nobody-claims)                                                                                                                                                                                                                                                                                                                                  |

## The front door

- `/` is the only address of this simulator outside its three namespaces. It redirects to `/ui`.
- A `GET` of it raises no fault. A method it does not answer and a failure raised before routing both do (live probe):
  `POST /` answers `405`, and `GET /` with the database stopped answers `500`, because the route-alias filter reads the
  database for it. So `/` is inside this mechanism, and it is not nobody's.
- `/` is named once, in `kernel/ThisSimulatorsOwnAddresses.THE_ADDRESS_A_TESTER_TYPES`, which
  `platform/BareHostNameConfiguration.java` reads, so the address that redirects and the address this mechanism leaves
  alone cannot drift apart.
- It is **not** in `RESERVED_FOR_THIS_SIMULATOR`. That list refuses a provider's wire namespace and a route alias
  *target* inside it. A route alias may still be bound from the bare root of a host and is resolved there (inference:
  `RouteAliasGrammar.keyOf` refuses no path, and only the alias filter's early return skips a reserved namespace).

## What a provider answers

| Fault, in a provider's namespace                                                               | Answer                                                                                                                                                                       |
|------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| one its contract publishes an answer for                                                       | that provider's own envelope                                                                                                                                                 |
| an unserved address, or a method an address does not answer, where its contract publishes nothing | the provider says its contract publishes nothing, and the core writes this simulator's `text/plain` diagnostic at the status nothing else chose, naming the provider and what its contract publishes instead (simulator decision) |
| a failure of its platform its contract publishes nothing for                                   | the status nothing else chose, no body and no `Content-Type` (simulator decision)                                                                                            |

- The `text/plain` diagnostic is not a shared error body: no provider of this build answers a client in `text/plain`,
  so it cannot be read as any provider's shape. An envelope in the vendor's field names, invented because the vendor
  publishes none, is indistinguishable from the vendor's to every client that logs one, so it is never written.
- A bodyless `5xx` emits nothing the vendor never sends and reads as no vendor envelope. `text/plain` is a content type
  none of those platforms sends, so a generated client dispatching on content type, or one with a strict `Accept`, would
  behave differently than against the real thing.
- Vendors publish that shape (published rule): 5 of the 23 `5xx` declarations under autra's `/v1/acquiring` carry no
  body at all, `capture` and `void` among them at `502` (`doc/providers/autra/README.md`, "Error Catalogue").
- Every provider publishes nothing for a failure of its own platform except autra on `/v1/acquiring`, which is answered
  in its own envelope. Every other namespace, autra's other namespaces among them, gets no body.
- The reason is on the trail instead, in a row written before the client can read it back
  ([the trail row](#the-trail-row-of-a-failure-nothing-answered)).
- `WireAnswer` refuses bytes handed over without a media type, so the bodyless answer is the only unlabelled one.

| Provider  | An address it does not serve                                       | A method an address does not answer                                  | A failure nothing else answered                                                                                                                                                                                                                     | Citation                                                                                       |
|-----------|--------------------------------------------------------------------|----------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------|
| Stripe    | `404`, `error` with `type=invalid_request_error` and no `code`     | the same `404`: `405` is outside the published status list           | nothing published: `api_error` is a type, and no code, message or body is published for a failure of the platform, so a bodyless `5xx`                                                                                                            | `doc/providers/stripe/README.md`, "Authentication and Transport", "Required Error Shape"       |
| Worldline | `404` `errorResponse`, no `errors.id` and no `errors.errorCode`    | `405`, which the vendor instructs a caller to expect outside its list | nothing published: `500`, `502`, `503` and the `IO_ERROR` category are published, and no `errors.id` or `errors.errorCode` for a failure of the platform itself, so a bodyless `5xx`                                                              | `doc/providers/worldline/README.md`, "Error Shape"                                             |
| Grow      | nothing published                                                  | nothing published                                                    | nothing published: every documented answer is HTTP `200` with the outcome in the body, and no `5xx` appears anywhere, so a bodyless `5xx`                                                                                                         | `doc/providers/grow/README.md`, "Routes", "Error Scenarios"                                    |
| Autra     | nothing published                                                  | nothing published                                                    | `500 application/json` `{"errors":[{"code":"INTERNAL_ERROR","msg":"Falha interna."}]}` on `/v1/acquiring`; nothing published on its token route or its hosted card page, so a bodyless `5xx` there                                                | `doc/providers/autra/README.md`, "Error Catalogue"                                             |
| Azericard | nothing published                                                  | nothing published                                                    | nothing published for a failure of the gateway itself: what the vendor publishes is HTTP `200` carrying either a signed refusal or an unsigned HTML page, and neither answers a fault of the platform behind it, so a bodyless `5xx`              | `doc/providers/azericard/README.md`, "Routes and Response Formats", "Error and Fault Scenarios" |

## One mechanism per namespace

- The ERROR-dispatch filter owns the fault: `kernel/http/internal/AWireFaultIsAnsweredByWhoeverWasAskedFilter.java`
  asks `WhoeverWasAsked`, which asks the module whose namespace covers the address and then any surface that claims it.
- No `*ApiController` catches it, so one namespace answers one fault in one media type whatever layer the failure arose
  in. A controller catching `RuntimeException` would answer database, state-machine and mapping failures itself.
- The one exception a provider catches on this path is one it decided: a held delivery abandoned or timed out is an
  answer about the simulator's own scenario machinery, not a failure nothing planned for.
- A module is asked with the address as well as the fault, because a contract may publish one shape on one namespace
  and nothing on another: autra publishes a `500` body on `/v1/acquiring` and no `5xx` at all on its token route.

## An address nobody claims

Simulator decision.

- Answer: the status nothing else chose, no body and no `Content-Type`, at every fault that reaches it.
  `WhoeverWasAsked.nobodyClaims` is asked last, after the modules and the surfaces. The address is nobody's when
  `ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt` is false for it and no `ASurfaceOfThisSimulator` owns it.
- One address answers one shape: a `404` and a `5xx` there are the same bytes, and so is what an API client and a
  browser receive. That holds for an address nobody claims and is **not** a rule of the application: at the contested
  path it does not hold (see [the shape table](#every-shape-published-where-nothing-answered)).
- The core writes its `text/plain` diagnostic only where it has somebody to name (the provider whose contract publishes
  nothing, or the contested path and its providers). Here there is nobody to name, and a diagnostic with no fact in it
  is prose, so none is written.
- All three faults reach such an address and are answered the same way. Measured (live probe): `GET /zzz` and
  `OPTIONS /zzz` answer `404`, and `TRACE /zzz` answers `405`, because the connector refuses that method before any
  filter of this application runs (tomcat's `allowTrace` is left at its default). No route is mapped at such an address,
  so no handler of this application raises the `405` itself.
- No row can be filed (see [the trail row](#the-trail-row-of-a-failure-nothing-answered)), so the mechanism writes one
  `INFO` line of the server log naming the method, the address and the status, for every fault it answers there
  (`WhoeverWasAsked.WHAT_THE_SERVER_LOG_SAYS`). Without it a mistyped address leaves nothing a tester can read: a `5xx`
  there logs a stack trace carrying neither the path nor the method.
- That line is the only logger in the main sources, and the only channel left: the wire is silent, the trail has no
  key, and no control route or screen publishes the fault. A `text/plain` body would have said the same thing on the
  wire and is refused for the reason above.
- The method on that line is the method the client asked with for every fault a filter of this application saw, which
  is every `404` and every `5xx`. For a method the connector refused, nothing remembers it (no
  `jakarta.servlet.error.*` attribute carries the method), so the line reports the dispatch's own, and the address and
  the status identify the request. Claiming a method there would be the misattribution the trail's invariants prevent.
- The predicate reads the raw request URI out of `jakarta.servlet.error.request_uri`, while tomcat routes on the
  normalised path, so a path parameter on a reserved prefix segment reads as nobody's. Measured (live probe):
  `/__simulator;x=1/nothingHere` and `/ui;x=1/nothingHere` answer a bodyless `404`, while
  `/__simulator/nothingHere;x=1` and `/ui/nothingHere;x=1` answer spring's envelope.
- The surfaces half of the predicate changes no answer in this build, because the one surface owns `/__simulator`,
  which is reserved already. It states the rule (a surface that was asked and published nothing for a fault decided
  that) instead of resting on the registry holding one surface inside a reserved namespace.

## The trail row of a failure nothing answered

- The filter that answers the failure records one `INBOUND_REQUEST` row under the provider that owns the address (the
  module whose namespace covers it, or the provider an address of the control API names), with the cause chain under
  `causes` (`kernel/audit/ActionTrail.java`, `kernel/audit/TheCausesOfAFailure.java`). The field that carries the chain
  is the row's fact bag, the same field a control action's facts are recorded in. The screens read the same chain for a
  `/ui` address.
- Run: the run the `X-Simulator-Test-Run-Id` header named, else the run the query named, because resolution reads the
  header before every other rule (`kernel/http/WhoeverWasAsked.java`). A header naming a run this simulator holds
  nothing under, a value outside the shape of an id, or two runs, files the row under `UNKNOWN` and the query is not
  read, as resolution fails there too. No header and a query naming no run, or one no namespace can hold, also files it
  under `UNKNOWN`. An error dispatch cannot read a run out of a body nothing parsed, and `UNKNOWN` is the id this build
  already uses for a resolution that failed.
- `GET /__simulator/{provider}/audit?testRunId=UNKNOWN` reads those rows, and so do `/ui/audit` and `/ui/correlation`,
  the two screens whose whole subject is the trail of one namespace.
- The row is written before the answer reaches the wire, so a client that meets the `500` and reads the trail on the
  same connection finds it. The answer is written whatever the record did (`try`/`finally`), so an unreachable trail
  does not cost the client its answer.
- Not a refusal: `RefusedActionStatus.refuses` is the client errors alone, and a row of a control surface carrying `5xx`
  names no `RefusalSubject` and may not name one. A refusal is a decision this simulator published; `500` is the absence
  of one.
- Method: the method the client asked with, read off the dispatch that still had it (`THE_METHOD_THE_CLIENT_ASKED_WITH`,
  remembered as the request arrives). An error dispatch reports its own method and no `jakarta.servlet.error.*`
  attribute carries the client's, so reading it off the error dispatch would file `POST /v1/acquiring/payments` as
  `GET /v1/acquiring/payments`, a published operation of the same provider. `RecordedRefusals`' invariants forbid that.
- Redaction: the cause chain is redacted before storage, not on the way out. Each cause keeps its exception's simple
  class name and what it said, with every fully-qualified type name collapsed to its simple name and everything a driver
  quotes back in brackets replaced by the one `[redacted]` marker this build uses everywhere
  (`kernel/audit/TheCausesOfAFailure.java`). The trail travels in run bundles and bug-report bundles, and a diagnostic of
  this build names the field and never the value.
- An address no provider and no surface owns leaves no row. The trail is keyed by provider: the `provider` column is
  `not null`, a row filed under a provider the address never named is a row no tester of it asked for, and a reserved id
  is not a key a tester can read a row back through. Measured (live probe): `GET /__simulator/nobody/audit?testRunId=UNKNOWN`
  answers `404` `{"message":"unknown provider; this simulator knows [autra, azericard, grow, stripe, worldline]"}`,
  because every control route resolves `ProviderRegistry.find` before it reads, and the screens are offered only the
  names the registry holds (inference, `ui/CorrelationController.java`). The reserved run `UNKNOWN` is a different case
  and applies wherever a row is written: a run is a namespace inside one provider's trail, and that provider is known.
- For such an address the reason is in the server log, which under the container deployment means `docker logs`.
  `AnAddressNobodyClaimsIntegrationTest` pins that an `ERROR` entry there carries the cause chain of exactly this
  failure.
- Nothing in this build calls `HttpServletResponse.sendError`, so a `5xx` at such an address is always a raised failure,
  and the container logs every one that reaches it. A filter or handler that swallowed such a failure and set the status
  itself would take the only channel left, which is what that test guards.

## No exception handler answers this build's own faults

- No `@ExceptionHandler` answers an exception of this build's own packages. An architecture test refuses one in either
  spelling of that annotation
  (`ArchitectureRulesTest.an_exception_handler_answers_only_a_fault_raised_before_a_route_decided`). Spring reads the
  exceptions a handler answers off the annotation where it names any, and off the handler's parameters where it names
  none, so the rule reads both.
- Reason: a refusal this simulator decided is answered and recorded by the route that decided it, which holds the run
  the row belongs to, the subject it names and the words it was answered in; a handler holds none of the three. An
  exception that escapes such a route is a defect, and reaches the mechanism above as a `5xx` carrying a row, rather
  than a client error carrying nothing a tester can read afterwards.
- That rule covers one mechanism. The others carry their own: nothing declares a `@ControllerAdvice`
  (`nothing_declares_a_controller_advice`), and no exception class outside the screens' package carries a
  `@ResponseStatus` (`no_fault_outside_the_screens_carries_a_status_of_its_own`), which would answer a status from
  wherever the exception was raised, in Spring Boot's envelope and with nothing on the trail.
- The screens' package is excepted from the `@ResponseStatus` rule: an address they do not serve is answered by a page of theirs
  (`ui/UnknownContributedScreenException.java`), and their error attributes are the one `HandlerExceptionResolver` of
  this build (`ui/WhatAScreenCouldNotDo.java`, a `DefaultErrorAttributes`).
- The control API answers a body it could not read with an `@ExceptionHandler` on its own controller: see
  [control-api-faults.md](control-api-faults.md#a-body-the-control-api-could-not-read).

## Every shape published where nothing answered

The full set. A client or CI suite that parses what this application answers off its routes reads exactly these. Each
row is probed against a running simulator or pinned by a test; rows marked `live probe` are measured rather than
decided.

A provider's own envelope may carry headers beside its body, such as a payer page's policy and
`Cache-Control: no-store`. Their names are tokens and their values one line. `Content-Type` and `Content-Length` are
never among them, because the body and its media type decide them, nor `Set-Cookie` and `Transfer-Encoding`, which no
answer off a route decides.

| Where it was asked                                    | Fault                                                                                                                   | What it answers                                                                                                                                                                                                                                                                     | Evidence           |
|-------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------|
| a provider's namespace                                | one its contract publishes an answer for                                                                                | that provider's own envelope: one of the [error shapes](provider-routes.md#error-shapes-are-per-provider)                                                                                                                                                                             | published rule     |
| a provider's namespace                                | an address it does not serve, or a method one of its addresses does not answer, where its contract publishes nothing   | this simulator's `text/plain` diagnostic naming the provider and what its contract publishes instead                                                                                                                                                                                | simulator decision |
| a provider's namespace                                | a failure nothing else answered, **where its contract publishes nothing for a failure of its own platform**             | no body, no `Content-Type`, at the status nothing else chose                                                                                                                                                                                                                        | simulator decision |
| `/v1/acquiring`                                       | a failure nothing else answered                                                                                         | autra's own `500 application/json` `{"errors":[{"code":"INTERNAL_ERROR",…}]}`, because autra publishes one there: the row above is conditional and this is the condition failing. Measured with the database stopped: an unserved address of this namespace answers that envelope, while one of grow's and one of azericard's answer nothing | published rule     |
| a path exactly one provider publishes under           | any                                                                                                                     | whatever that provider's namespace would answer, by the three rows above                                                                                                                                                                                                            | simulator decision |
| a path more than one provider publishes under (`/v1`) | an address nobody serves, a method nobody answers                                                                       | this simulator's `text/plain` diagnostic naming the contested path and every provider publishing under it                                                                                                                                                                           | simulator decision |
| a path more than one provider publishes under (`/v1`) | a failure nothing else answered                                                                                         | no body, no `Content-Type`. With the row above this is an asymmetry: two statuses at one address answer two shapes, because there are providers to name for one fault and nothing to be faithful to for the other                                                                 | simulator decision |
| an address nobody claims                              | any of the three                                                                                                        | no body, no `Content-Type`, at the status nothing else chose, and one `INFO` line of the server log naming method, address and status                                                                                                                                               | simulator decision |
| `/__simulator`                                        | a failure nothing planned for                                                                                           | `500 application/json` `{"message": …}`                                                                                                                                                                                                                                             | simulator decision |
| `/__simulator`, `/actuator`                           | an address not served                                                                                                   | spring's `{"timestamp","status","error","path"}` to a client asking for JSON, and spring's Whitelabel HTML page to a browser `Accept`. The surface publishes no answer for this fault                                                                                               | live probe         |
| `/__simulator`, `/actuator`                           | a method one of its addresses does not answer                                                                           | the same two shapes: `PUT /__simulator/grow/audit` and `PUT /actuator/health` both answer `405`, the envelope to JSON and the Whitelabel page (285 bytes) to a browser                                                                                                             | live probe         |
| `/__simulator`                                        | a `Content-Type` no route of it reads                                                                                   | the same two shapes at `415`: the envelope to JSON and the Whitelabel page (289 bytes) to a browser, and no row, because no reader of the API was chosen and nothing of the body was read. The surface publishes no answer for this fault                                         | live probe         |
| `/ui`                                                 | an address not served, browser `Accept`                                                                                 | the `not-served` page inside the screens' shell, carrying the cause chain where nothing decided the status (`ui/TheScreenAnErrorIsDrawnOn.java`, `ui/WhatAScreenCouldNotDo.java`)                                                                                                   | simulator decision |
| `/ui`                                                 | a method one of its addresses does not answer, browser `Accept`                                                         | `302` with `Location` back to the address a refresh lands on, and an empty body, not the `not-served` page. `POST`, `PUT` and `TRACE` on `/ui/dashboard` all answer that way (`ui/TheScreenAnErrorIsDrawnOn.java`, `ui/WhereARefreshLands.java`)                                  | live probe         |
| `/ui`                                                 | a `Content-Type` no route reads                                                                                         | not a fault there: no screen reads a body through a message converter (every screen route binds query or form parameters), so the declared type is never consulted and the screen answers its page. `POST /ui/configuration/account` with `Content-Type: text/plain` answers `200` and the page | live probe         |
| `/ui`                                                 | any, JSON `Accept`                                                                                                      | spring's envelope widened by `message`, `provider`, `testRunId` and `theRunItWasIn`, and by `causes` where nothing decided the status. No screen publishes an answer for a JSON `Accept`                                                                                           | live probe         |
| `/`                                                   | a method it does not answer                                                                                             | spring's envelope to a client asking for JSON and the Whitelabel page to a browser: `POST`, `PUT`, `DELETE`, `PATCH` and `TRACE` all answer `405`                                                                                                                                   | live probe         |
| `/`                                                   | a failure raised before routing                                                                                         | the same two shapes, at `500`                                                                                                                                                                                                                                                       | live probe         |

Not in this table, because they are answers: a method a route does answer, a body a provider refused, a body the control
API could not read, and every other decision this simulator published.
