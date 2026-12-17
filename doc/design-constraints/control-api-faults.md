# Control API Faults

How the control API (`/__simulator`) answers what it did not plan for. An address under `/__simulator` belongs to no
provider; a surface of this simulator claims it the way a module claims its namespaces
(`kernel/http/ASurfaceOfThisSimulator.java`, `control/TheControlApiInItsOwnWords.java`). Who is asked, and the trail row
a failure leaves, are in [unanswered-requests.md](unanswered-requests.md).

## A failure nothing planned for

- Answered `500 application/json` with the one `message` field every other refusal of that API carries. Spring Boot's
  own `{"timestamp", "status", "error", "path"}` would be a second shape on the same route, which a client cannot read
  against one contract.
- The message names no exception, class, stack frame, SQL or file path, and does not repeat what the failure said: a
  real provider does not leak the words of what is in front of it, and nor does this simulator.
- The surface publishes no answer for an address that API does not serve.

## A body the control API could not read

A refusal this API decided, leaving one row.

- Owner: the handler that answers it, not a route. Argument resolution raises it before the route body runs, so the
  handler is the last place holding the request. It is an `@ExceptionHandler` on the controller that owns the routes,
  because nothing here is a `@ControllerAdvice` (`control/SimulatorControlController.java`).
- Answer: `400` in this API's own shape, `message` beside the `properties` the reading stopped at, not Spring Boot's
  envelope, so a suite parsing what this API refuses reads one contract. Both shapes a refusal of this API is answered
  in are published for every route as an `anyOf` over `ControlError` and `ControlRefusal` (`control.json`).
- Words: this build's own, never the reader's. A body nothing parsed is where a mistyped credential is still sitting,
  and what the reader said about it is not published or stored anywhere. Only the fields are, read off the path the
  reader's failure carries and nothing else of it, spelled the way every other refusal of this API spells a property:
  `accounts[0].configuration` (`control/ABodyTheControlApiCouldNotRead.java`).
- `properties` is absent from the row and the answer where the failure named no field (a body whose first bytes stopped
  the reader, or a route handed no body at all, which this API refuses as the one decision it is), rather than present
  and empty: an empty list would tell a tester this API named a field and lost it. Absent from the answer means the
  `message`-only `ControlError`; a refusal that names a property is a `ControlRefusal`, where `properties` is required
  and never empty.
- The row is a refusal, not a failure: `400` is a status this simulator decided. Its subject is `NO_OBJECT_WAS_NAMED`
  over the body itself, because nothing read the body and no object of the run was named in it.
- Run: the run the request named in its query, where the route it was heading to reads its run from its query, and
  `UNKNOWN` otherwise. Never the default run this API applies to a body it read, and never a query parameter the route
  does not read: either would show a tester a call that may have named another run. Of the routes that read a body,
  only `POST /scenarios/{scenarioId}/copy` reads its run from its query; the rest name it in the body, which is what
  nothing parsed. The route is the `HandlerMethod` Spring offers the handler, and whether it reads a run there is read
  off its own `@RequestParam`s (in either spelling of that annotation), not off a list of addresses
  (`control/ABodyTheControlApiCouldNotRead.java`).
- An address naming a provider this build does not serve answers `404` in this API's words and leaves no row, as every
  route of it does, because the trail is keyed by provider.
- A method a route does not answer, and a `Content-Type` no route reads, are different faults, each decided before any
  body is read, and each keeps [its own shape](#the-shapes-a-client-must-parse). No reader is chosen for a
  `Content-Type` this API does not read, so nothing of the body was looked at, and the handler holds no fields to name
  and no words of its own. Measured (live probe): `PUT /__simulator/grow/config -H 'Content-Type: text/plain'` answers
  `415` `{"timestamp","status","error","path"}` and leaves no row
  (`RefusedActionsIntegrationTest.a_content_type_no_route_of_this_api_reads_is_turned_away_before_any_reader_and_leaves_none`).

## The shapes a client must parse

Simulator decision. The namespace answers three shapes, and a CI suite that parses control-API errors reads all three.

| Fault                                                                                        | Answer                                                                                                                       |
|----------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------|
| a failure nothing planned for                                                                | `500` `{"message": ...}`                                                                                                     |
| a body a reader was handed and could not parse                                               | `400` `message`, plus `properties` where it named one                                                                        |
| an address not served, a method an address does not answer, a `Content-Type` no route reads | Spring Boot's `{"timestamp", "status", "error", "path"}` to a JSON `Accept`, and its Whitelabel HTML page to a browser `Accept` (live probe) |

- The surface publishes no answer for the three faults of the last row. Measured (live probe): Whitelabel pages of 276
  bytes at `404`, 285 at `405` and 289 at `415`, and the envelope to a JSON `Accept` at each.
- The unreadable body answers in this API's shape because its handler still holds the request and the route that would
  have decided it never ran. The three faults of the last row are decided on what a request says it is (its address,
  its method, the type of its body) before any reader is chosen.
