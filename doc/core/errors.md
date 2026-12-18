# Faults and Error Shapes

An address under `/__simulator` belongs to no provider: a surface of this simulator claims it the way a module claims
its namespaces (`kernel/http/ASurfaceOfThisSimulator.java`, `control/TheControlApiInItsOwnWords.java`).
Who is asked, and the trail row a failure leaves: [unanswered requests](../design-constraints/unanswered-requests.md).
What the screens answer: [route separation](../ui/README.md#route-separation).

## Shapes

Every shape a client of `/__simulator`, `/actuator` and `/` can meet. A CI suite parsing control-API errors reads
all of them. Only the first two rows are this API's own. The rest are what the container answers where this API
publishes nothing.

| Where                         | Fault                                          | Answer                                                                                                                                | Evidence                        |
|-------------------------------|------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|---------------------------------|
| `/__simulator`                | a failure nothing planned for                  | `500 application/json` `{"message": …}`                                                                                               | simulator decision              |
| `/__simulator`                | a body a reader was handed and could not parse | `400` `message`, plus `properties` where it named one                                                                                 | simulator decision              |
| `/__simulator`, `/actuator`   | an address not served                          | Spring Boot's `{"timestamp","status","error","path"}` to a JSON `Accept`, its Whitelabel HTML page to a browser `Accept` (276 bytes under `/__simulator`) | measured against this simulator |
| `/__simulator`, `/actuator`   | a method an address does not answer            | the same two shapes at `405` (Whitelabel 285 bytes): `PUT /__simulator/grow/audit` and `PUT /actuator/health`                         | measured against this simulator |
| `/__simulator`                | a `Content-Type` no route reads                | the same two shapes at `415` (Whitelabel 289 bytes), and no trail row: `PUT /__simulator/grow/config` with `Content-Type: text/plain` | measured against this simulator |
| `/`                           | a method it does not answer                    | the same two shapes at `405`: `POST`, `PUT`, `DELETE`, `PATCH` and `TRACE`                                                            | measured against this simulator |
| `/`                           | a failure raised before routing                | the same two shapes at `500`                                                                                                          | measured against this simulator |

- The surface publishes no answer for an address it does not serve, a method it does not answer or a `Content-Type` it
  does not read. Each is decided on what a request says it is (its address, its method, the type of its body) before
  any reader is chosen, so nothing of the body was looked at, and the handler holds no fields to name and no words of
  its own
  (`RefusedActionsIntegrationTest.a_content_type_no_route_of_this_api_reads_is_turned_away_before_any_reader_and_leaves_none`).

## A failure nothing planned for

- It carries the one `message` field every other refusal of this API carries. Spring Boot's own envelope would be a
  second shape on the same route, which a client cannot read against one contract.
- The message names no exception, class, stack frame, SQL or file path, and does not repeat what the failure said.

## A body the control API could not read

A refusal this API decided, and it leaves one row.

- Owner: the handler that answers it, not a route. Argument resolution raises it before the route body runs, so the
  handler is the last place holding the request. It is an `@ExceptionHandler` on the controller that owns the routes,
  because nothing here is a `@ControllerAdvice` (`control/SimulatorControlController.java`). It answers in this API's
  shape because the route that would have decided it never ran.
- Answer: `400` in this API's own shape, `message` beside the `properties` the reading stopped at. Both shapes a refusal
  of this API is answered in are published for every route as an `anyOf` over `ControlError` and `ControlRefusal`
  (`control.json`).
- Words: this build's own, never the reader's. A body nothing parsed is where a mistyped credential is still sitting,
  and what the reader said about it is not published or stored anywhere. Only the fields are, read off the path the
  reader's failure carries and nothing else of it, spelled as other refusals spell it: `accounts[0].configuration`
  (`control/ABodyTheControlApiCouldNotRead.java`).
- `properties` is absent from the row and the answer where the failure named no field (a body whose first bytes stopped
  the reader, or a route handed no body at all), rather than present and empty: an empty list would tell a tester this
  API named a field and lost it. Absent from the answer means the `message`-only `ControlError`. A refusal that names a
  property is a `ControlRefusal`, where `properties` is required and never empty.
- The row is a refusal, not a failure: `400` is a status this simulator decided. Its subject is `NO_OBJECT_WAS_NAMED`
  over the body itself, because nothing read the body and no object of the run was named in it.
- Run: the run the request named in its query, where the route it was heading to reads its run from its query, and
  `UNKNOWN` otherwise. Never the default run this API applies to a body it read, and never a query parameter the route
  does not read: either would show a tester a call that may have named another run. Of the routes that read a body,
  only `POST /scenarios/{scenarioId}/copy` reads its run from its query. The rest name it in the body, which is what
  nothing parsed. Whether the route reads a run there is read off the `@RequestParam`s (in either spelling of that
  annotation) of the `HandlerMethod` Spring offers the handler, not off a list of addresses
  (`control/ABodyTheControlApiCouldNotRead.java`).

## The front door, `/`

- `/` is the only address of this simulator outside its three namespaces. It redirects to `/ui`.
- A `GET` of it raises no fault. A method it does not answer and a failure raised before routing both do
  ([shapes](#shapes)): `GET /` with the database stopped answers `500`, because the route-alias filter reads the
  database for it. So `/` is inside the fault mechanism, and it is not nobody's.
- `/` is named once, in `kernel/ThisSimulatorsOwnAddresses.THE_ADDRESS_A_TESTER_TYPES`, which
  `platform/BareHostNameConfiguration.java` reads, so the address that redirects and the address the mechanism leaves
  alone cannot drift apart. Why a route alias may still be bound from it:
  [route aliases](../design-constraints/provider-routes.md#route-aliases).
