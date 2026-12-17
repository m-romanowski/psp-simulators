# Unanswered Requests

What answers a request that reaches no operation: an address a namespace does not serve, a method one of its addresses
does not answer, or a failure raised before or outside a route that nothing answered. How the control API and `/`
answer their own faults is in [core, Faults and Error Shapes](../core/errors.md#faults-and-error-shapes), the screens',
in [ui, Route separation](../ui/README.md#route-separation).

"The status nothing else chose" is the status the container had already set when the mechanism was asked.

## Who is asked

- The core does two things and no more: it recognises which provider's namespace an address belongs to, and asks that
  provider. The provider decides the status, the media type, the field names and the bytes.
- An address no provider claims may belong to a surface of this simulator, which is asked the same way. Modules are
  asked before surfaces.
- The split is `kernel/spi/ProviderWireRoutes.java` (the namespaces a module claims) and
  `kernel/spi/ProviderWireAnswer.java`. Namespaces match on segment boundaries, because several providers answer under
  `/v1`, and autra's `/tokenize` begins with azericard's `/token`.
- The `ProviderWireRoutes` constructor refuses a namespace inside an address this simulator serves itself, listed once in
  `kernel/ThisSimulatorsOwnAddresses.java` (`/__simulator`, `/ui`, `/actuator`) and read from there by the route alias
  grammar and the control surface. Reason: a module naming `/__simulator` would be asked first and would hand a tester
  on the control API a vendor envelope.

## Nested and contested namespaces

- Two namespaces of different providers may cover one address, one inside the other: the deeper one answers it
  (`ProviderWireRoutes.theDeepestClaimOn`). Tranzila's `/v2/handshake/create` lies inside worldline's `/v2` and takes
  the addresses under it. Every other address under `/v2` is worldline's.
- Two providers claiming one namespace at one depth are refused at application start
  (`ProviderWireRoutes.refuseTwoClaimingOneNamespace`), so no answer depends on the order the modules are listed in.
- An address no namespace covers is read through the paths above it, deepest first
  (`WhatAProviderAnswersOffItsRoutes.fromTheDeepestSegmentUp`). The root is never one of them: every namespace lies
  under `/`, and reading an address through it would take the screens.
- Exactly one provider publishes under a path above it: that provider is asked, as if the address were in its
  namespace. A client that mistyped the segment below could have meant no one else. Example: `/api` is grow's alone.
  The set is derived from the declared namespaces. Worldline's `/hostedtokenization/tokenization/form` is in it because
  the published form path ends in a separator and the address without one is covered by nothing.
- More than one provider publishes under it (`/v1`): the core answers in this simulator's own voice
  (`WhatAProviderAnswersOffItsRoutes.thePathMoreThanOneProviderPublishesUnder`), naming the contested path, every
  provider publishing under it and the namespaces each answers there. Nothing in the address says which vendor it was
  aimed at, and an envelope of the wrong vendor is indistinguishable from that vendor's, so no provider is picked.
- No provider publishes under any path above it, and this simulator answers the address (`/ui`, `/__simulator`,
  `/actuator`, `/`): it keeps the answer it had.
- No provider publishes under any path above it and nothing of this simulator answers it:
  [an address nobody claims](#an-address-nobody-claims).

## What a provider answers

- A fault its contract publishes an answer for: its own envelope.
- An unserved address or unanswered method its contract publishes nothing for: the provider says so, and the core
  writes this simulator's `text/plain` diagnostic, at the status nothing else chose, naming the provider and what its
  contract publishes instead (`kernel/spi/WhatAProviderAnswersOffItsRoutes.java:theGapItNames`). An envelope in the
  vendor's field names, invented because the vendor publishes none, is indistinguishable from the vendor's to every
  client that logs one, so it is not written (one open defect, below).
- No provider envelope of this build is `text/plain`. The other `text/plain` answers are this simulator's own: a
  held response cut short, which each provider's controller answers (for example `GrowLightApiController`), and a
  transport-fault `SERVER_ERROR` (`kernel/fault/GatewayAnswer.java`), both in
  [A transport-fault 5xx is the gateway's](scenarios-and-faults.md#a-transport-fault-5xx-is-the-gateways), and a
  refusal a route decides on a call whose vendor publishes no answer (for example grow's
  [Resend on Demand](../providers/grow/callbacks.md#resend-on-demand-updatemyurl)). So the diagnostic cannot be read
  as a provider's envelope.
- A platform failure its contract publishes nothing for: no body. A bodyless `5xx` emits nothing the vendor never
  sends, while a `text/plain` body would make a client dispatching on content type, or with a strict `Accept`, behave
  differently than against the real thing. Vendors publish that shape (published rule): some of autra's `/v1/acquiring`
  `5xx` declarations carry no body ([autra, 5xx](../providers/autra/acquiring/errors.md#5xx)).
- The reason is on the trail instead, in a row written before the client can read it back
  ([the trail row](#the-trail-row-of-a-failure-nothing-answered)).
- `WireAnswer` refuses bytes handed over without a media type, so the bodyless answer is the only unlabelled one.
- Each provider's contract records what it publishes for the three faults, not always in its errors file: for example
  [worldline, Simulator Decisions](../providers/worldline/errors.md#simulator-decisions) and
  [grow, Requests Grow Never Read](../providers/grow/transport-and-credentials.md#requests-grow-never-read).
- Worldline and tranzila answer an unserved address or an unanswered method in their own envelopes (simulator
  decision: [worldline, Simulator Decisions](../providers/worldline/errors.md#simulator-decisions),
  [tranzila, Error Shape](../providers/tranzila/status-and-errors.md#error-shape)). Vendor: tranzila publishes nothing
  for either. Worldline publishes no status, and its troubleshooting page's example for a wrong endpoint is "header
  content-lenght = 0", an empty body, while its schema states "We use JSON for all of our payloads, including error
  messages."
- **Open defect** against the rules above (`provider/autra/AutraBankingWireFaults.java:theAnswerTo`). Vendor: autra
  publishes nothing for an unserved address or an unanswered method under `/v1/banking`, so the rules above give it the
  `text/plain` diagnostic. It declares `5xx` there per operation only: 19 declarations (7×`500`, 5×`502`, 7×`503`), 3
  with an `application/json` `Error` body and 16 with none, and none on the pix-keys, webhook, charge and reversal
  operations listed in [autra, 5xx](../providers/autra/acquiring/errors.md#5xx), so a platform failure there is a
  bodyless `5xx`. Simulator: autra's own `Error` shape, `{"errors":[{"code","msg"}]}`, with codes of this simulator's,
  `404 NOT_FOUND` and `405 METHOD_NOT_ALLOWED`, and `500 INTERNAL_ERROR` `Falha interna.`
  ([autra, Pix Banking Errors](../providers/autra/pix-banking/errors.md)).

## One mechanism per namespace

- The ERROR-dispatch filter owns the fault: `kernel/http/internal/AWireFaultIsAnsweredByWhoeverWasAskedFilter.java`
  asks `WhoeverWasAsked`, which asks the module whose namespace covers the address and then any surface that claims it.
- No `*ApiController` catches it, so one namespace answers one fault in one media type whatever layer the failure arose
  in. A controller catching `RuntimeException` would answer database, state-machine and mapping failures itself.
- The one exception a provider catches on this path is one it decided: a held delivery abandoned or timed out is an
  answer about the simulator's own scenario machinery, not a failure nothing planned for.
- A module is asked with the address as well as the fault, because a contract may publish one shape on one namespace
  and nothing on another (autra: [5xx](../providers/autra/acquiring/errors.md#5xx)).

## An address nobody claims

Simulator decision.

- `WhoeverWasAsked.nobodyClaims` is asked last, after the modules and the surfaces. The address is nobody's when
  `ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt` is false for it and no `ASurfaceOfThisSimulator` owns it.
- One address answers one shape: a `404` and a `5xx` there are the same bytes, for an API client and a browser alike.
- No diagnostic is written: there is no provider to name.
- All three faults reach such an address. Measured against this simulator: `GET /zzz` and `OPTIONS /zzz` answer `404`,
  and `TRACE /zzz` answers `405`, because the connector refuses that method before any filter runs (tomcat's
  `allowTrace` is left at its default). No route is mapped there, so no handler of this application raises the `405`.
- The mechanism writes one `INFO` line of the server log naming the method, the address and the status, for every fault
  it answers there (`WhoeverWasAsked.WHAT_THE_SERVER_LOG_SAYS`). Without it a mistyped address leaves nothing a tester
  can read: a `5xx` there logs a stack trace carrying neither the path nor the method. It is the only logger in the main
  sources, and the only channel left: the wire is silent, the trail has no key
  ([below](#the-trail-row-of-a-failure-nothing-answered)), and no control route or screen publishes the fault.
- The method on that line is the client's for every fault a filter saw, which is every `404` and every `5xx`. For a
  method the connector refused nothing remembers it (no `jakarta.servlet.error.*` attribute carries the method), so the
  line reports the dispatch's own, and the address and status identify the request.
- The predicate reads the raw request URI out of `jakarta.servlet.error.request_uri`, while tomcat routes on the
  normalised path, so a path parameter on a reserved prefix segment reads as nobody's. Measured against this simulator:
  `/__simulator;x=1/nothingHere` and `/ui;x=1/nothingHere` answer a bodyless `404`, while
  `/__simulator/nothingHere;x=1` and `/ui/nothingHere;x=1` answer spring's envelope.
- The surfaces half of the predicate changes no answer in this build: the one surface owns `/__simulator`, which is
  reserved already (`control/TheControlApiInItsOwnWords.java:owns`).

## The trail row of a failure nothing answered

- The filter that answers the failure records one `INBOUND_REQUEST` row under the provider that owns the address (the
  module whose namespace covers it, or the provider an address of the control API names), with the cause chain under
  `causes` (`kernel/audit/ActionTrail.java`, `kernel/audit/TheCausesOfAFailure.java`). The chain is in the row's fact
  bag, the field a control action's facts are recorded in. The screens read the same chain for a `/ui` address.
- Run: the header's, else the query's, as [test-run resolution](../core/test-runs.md#test-run-resolution) reads them
  (`kernel/http/WhoeverWasAsked.java`). A header naming a run this simulator holds nothing under, a value outside the
  shape of an id, or two runs, files the row under `UNKNOWN` and the query is not read. So does no header with a query
  naming no run or one no namespace can hold. An error dispatch cannot read a run out of a body nothing parsed, and
  `UNKNOWN` is the id this build uses for a resolution that failed.
- `GET /__simulator/{provider}/audit?testRunId=UNKNOWN` reads those rows, and so do `/ui/audit` and `/ui/correlation`.
- The row is written before the answer reaches the wire, so a client that meets the `500` and reads the trail on the
  same connection finds it. The answer is written whatever the record did (`try`/`finally`), so an unreachable trail
  does not cost the client its answer.
- Not a refusal: `RefusedActionStatus.refuses` is the client errors alone, and a row of a control surface carrying `5xx`
  names no `RefusalSubject` and may not name one. A refusal is a decision this simulator published. `500` is the
  absence of one.
- Method: the client's, read off the dispatch that still had it (`THE_METHOD_THE_CLIENT_ASKED_WITH`, remembered as the
  request arrives). An error dispatch reports its own method, so reading it there would file
  `POST /v1/acquiring/payments` as `GET /v1/acquiring/payments`, a published operation of the same provider.
  `RecordedRefusals`' invariants forbid that.
- Redaction: before storage, not on the way out. Each cause keeps its exception's simple class name and what it said,
  with every fully-qualified type name collapsed to its simple name and everything a driver quotes back in brackets
  replaced by the one `[redacted]` marker (`kernel/audit/TheCausesOfAFailure.java`). The trail travels in run bundles
  and bug-report bundles, and a diagnostic names the field, never the value
  ([withholding-and-redaction.md](withholding-and-redaction.md#a-diagnostic-names-the-field-never-the-value)).
- An address no provider and no surface owns leaves no row: the `provider` column is `not null`, a row under a provider
  the address never named is one no tester of it asked for, and a reserved provider id is not a key a tester can read a
  row back through. The control API answers an unknown provider `404` (`kernel/spi/ProviderRegistry.java`,
  [core, Rules for Every Route](../core/README.md#rules-for-every-route)), and the screens offer only the names the
  registry holds (inference, `ui/CorrelationController.java`).
- The reserved run `UNKNOWN` is a different case and applies wherever a row is written: a run is a namespace inside one
  provider's trail, and that provider is known.
- For an address nobody owns the reason is in the server log, under the container deployment `docker logs`. Nothing in
  this build calls `HttpServletResponse.sendError`, so a `5xx` there is always a raised failure, and the container logs
  every one that reaches it. A filter or handler that swallowed such a failure and set the status itself would take
  that channel. `AnAddressNobodyClaimsIntegrationTest` guards it by pinning that an `ERROR` entry carries the cause
  chain of exactly this failure.

## No exception handler answers this build's own faults

- No `@ExceptionHandler` answers an exception of this build's own packages
  (`ArchitectureRulesTest.an_exception_handler_answers_only_a_fault_raised_before_a_route_decided`, the rule reads both
  the annotation's value and the handler's parameters).
- Reason: a refusal this simulator decided is answered and recorded by the route that decided it, which holds the run
  the row belongs to, the subject it names and the words it was answered in. A handler holds none of the three. An
  exception that escapes such a route is a defect, and reaches the mechanism above as a `5xx` carrying a row.
- Nothing declares a `@ControllerAdvice` (`nothing_declares_a_controller_advice`), and no exception class outside the
  screens' package carries a `@ResponseStatus` (`no_fault_outside_the_screens_carries_a_status_of_its_own`), which
  would answer a status from wherever it was raised, in Spring Boot's envelope and with nothing on the trail. The
  screens are excepted: an address they do not serve is answered by a page of theirs
  (`ui/UnknownContributedScreenException.java`), and their error attributes are the one `HandlerExceptionResolver` of
  this build (`ui/WhatAScreenCouldNotDo.java`, a `DefaultErrorAttributes`).

## Every shape published where nothing answered

Each row is probed against a running simulator or pinned by a test. A provider's own envelope may carry headers beside
its body, such as a payer page's policy and `Cache-Control: no-store`: tokens for names, one line for values, never
`Content-Type` or `Content-Length` (the body and its media type decide them), `Set-Cookie` or `Transfer-Encoding`.

| Where it was asked                                    | Fault                                                                                                                | What it answers                                                                                           | Evidence           |
|-------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------|--------------------|
| a provider's namespace                                | one its contract publishes an answer for                                                                             | that provider's own envelope                                                                              | published rule     |
| a provider's namespace                                | an unserved address or unanswered method, where its contract publishes nothing                                       | this simulator's `text/plain` diagnostic at the status nothing else chose, naming the provider and what its contract publishes instead | simulator decision |
| a provider's namespace                                | a failure nothing else answered, **where its contract publishes nothing for a failure of its own platform**          | no body, no `Content-Type`, at the status nothing else chose                                              | simulator decision |
| worldline's and tranzila's namespaces                 | an unserved address, an unanswered method                                                                            | that provider's own envelope: JSON, or html on tranzila's page hosts ([above](#what-a-provider-answers))  | simulator decision |
| `/v1/acquiring`                                       | a failure nothing else answered                                                                                      | autra's `500` envelope (see below)                                                                        | published rule     |
| `/v1/banking`                                         | an unserved address, an unanswered method                                                                            | autra's `Error` shape with this simulator's codes, `404 NOT_FOUND`, `405 METHOD_NOT_ALLOWED`                  | open defect ([above](#what-a-provider-answers)) |
| `/v1/banking`                                         | a failure nothing else answered                                                                                      | autra's `Error` shape, `500 INTERNAL_ERROR`                                                                | open defect ([above](#what-a-provider-answers)) |
| a path exactly one provider publishes under           | any                                                                                                                  | whatever that provider's namespace would answer                                                           | simulator decision |
| a path more than one provider publishes under (`/v1`) | an address nobody serves, a method nobody answers                                                                    | this simulator's `text/plain` diagnostic naming the contested path and every provider publishing under it | simulator decision |
| a path more than one provider publishes under (`/v1`) | a failure nothing else answered                                                                                      | no body, no `Content-Type`                                                                                | simulator decision |
| an address nobody claims                              | any of the three                                                                                                     | no body, no `Content-Type`, at the status nothing else chose, and one `INFO` log line                     | simulator decision |

- The `/v1/acquiring` row is the third row's condition failing: autra publishes `500 application/json`
  `{"errors":[{"code":"INTERNAL_ERROR",…}]}` there. Measured with the database stopped: an unserved address of this
  namespace answers that envelope, while one of grow's and one of azericard's answer nothing.
- At `/v1` two faults answer two shapes: there are providers to name for one fault and nothing to be faithful to for
  the other.
- Not in this table, because they are answers: a method a route does answer, a body a provider refused, and every other
  decision this simulator published.
