# Provider Routes

What a provider owns on its own routes, from the request it parses to the bytes it answers. A request that reaches no
operation is in [unanswered-requests.md](unanswered-requests.md).

## Authentication runs in provider code

Provider authentication runs inside provider code, after the body is parsed and the operation is known. It cannot be a
pre-routing filter.

| Provider  | Why                                                                                                                                                                                                                                                   | Citation                                                                                                                 |
|-----------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------|
| Grow      | credentials are multipart body fields, and differ per endpoint (`userId`+`pageCode`, `userId` only, or `pageCode` only). Whether credentials are checked before business rules also varies by operation                                               | `doc/providers/grow/README.md`, "Authentication and Transport", "Invalid Credentials"                                    |
| Azericard | `P_SIGN` covers operation-specific fields in a published order, with length prefixes. The algorithm is set per terminal. Four orders are published and two are the simulator's own. The operation is the body field `TRTYPE`                          | `doc/providers/azericard/README.md`, "Authentication, Signing and Transport", "Signature Field Order", "Shared Fields"   |

## The provider resolves the operation

The operation is not derivable from method and path. Operation resolution belongs to the provider and may need the
parsed body (`doc/providers/azericard/README.md`, "Routes and Response Formats"):

- Azericard's `POST /cgi-bin/cgi_link` carries authorization, pre-authorization, completion, reversal and status,
  selected by `TRTYPE` `0`/`1`, `21`, `22`/`24` and `90`.
- `POST /token/cgi_link` multiplexes card storage, stored-card payments and holds, and the completion and reversal of a
  hold.

## Test-run resolution can read the body

Rule 3 of resolution (credential binding) reads body fields: Grow's `userId`/`pageCode` and Azericard's `TERMINAL`. An
ambiguous resolution is `UNKNOWN`, so resolution must see every candidate before it chooses (`doc/core/README.md`,
"Common Simulator Control API").

## Route aliases

A route alias routes before the body is read, and supplies a candidate rather than a verdict.

- Rule 2 (route alias) is decided from the host and path, in a filter, before a handler is chosen. The filter rewrites
  the path and records the URL that was called.
- The filter adds one `TestRunCandidates` at the `ROUTE_ALIAS` rung. `TestRunResolution.of` still decides after the body
  is parsed: the header beats the alias, and the alias beats credentials.
- The filter never authenticates. The provider checks an aliased request against the accounts of that run.
- An alias `to` may not point inside `/__simulator`, `/ui` or `/actuator`, and requests to those paths are never looked
  up.
- A bound URL is unique across the whole simulator (the `simulator_route_alias` primary key). A second claim gets `422`.
  Only `DELETE /__simulator/{provider}/config/route-aliases` releases one.
- An alias may be bound from the bare root of a host: see [the front door](unanswered-requests.md#the-front-door).

## The outcome is in the body, not the HTTP status

Shared code must not derive success, failure or processing from the HTTP status of a provider response.

| Provider  | Where the outcome is                                                                                                              | Citation                                                                                                      |
|-----------|-----------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| Grow      | body `status=1`, or `status != 1` with `err`, always HTTP 200, even for credential failures. `status` is `1`, `"0"` or `0`        | `doc/providers/grow/README.md`, "Authentication and Transport", "Invalid Credentials", "Response Envelope"    |
| Azericard | the pair `ACTION`+`RC` in a signed body. A refusal is HTTP 200 with `ACTION=3`                                                    | `doc/providers/azericard/README.md`, "ACTION and RC", "Error and Fault Scenarios"                             |
| Autra     | `status` or `errors` present in the body, on the same endpoint as success. Capture alone reads 2xx as success                     | `doc/providers/autra/README.md`, "Where the Outcome Lives", "Capture Pre-Authorization"                       |

## A provider renders its own bytes

Provider response bodies are bytes, not shared-serialized DTOs. Shared code does not choose the content type, the field
names or the serializer.

- Azericard serves XML under `text/html` for every operation except `TRTYPE=90`, which is JSON. The field names differ
  between the two (`intref` against `intRef`). A missing field gets an HTML page. Values must reach the merchant exactly
  as signed (`doc/providers/azericard/README.md`, "Routes and Response Formats", "Authentication, Signing and
  Transport").
- Grow answers JSON, and its callbacks are form-encoded (`doc/providers/grow/README.md`, "Authentication and
  Transport").

## Request and response field names are two vocabularies

Request keys (`GrowFields`) and response keys (`GrowResponseFields`) are separate constant sets that never reference
each other, so a renamed request field cannot silently rename a response key. Envelope keys, contract-check expectations
and database column names keep their literals.

## Error shapes are per provider

Provider routes share no exception handler and no error body, because each provider has its own error shapes, some more
than one. Provider routes never return simulator-native payloads (`doc/ui/technical-ui-requirements.md`, "Route
Separation").

| Provider                                   | Shape                                                                                                                                                       | Citation                                                                       |
|--------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------|
| Stripe                                     | `error` with `type`, `code`, `message`                                                                                                                      | `doc/providers/stripe/README.md`, "Required Error Shape"                       |
| Grow                                       | `status=0` + `err`, at HTTP 200. The JSON types of `status` and `err.id` vary                                                                               | `doc/providers/grow/README.md`, "Response Envelope"                            |
| Autra (acquiring)                          | `errors[]` of `code`+`msg`. A decline adds `paymentID`. A `409` names no payment                                                                            | `doc/providers/autra/README.md`, "Error Catalogue", "Idempotency"              |
| Autra (OAuth)                              | a single `error` string                                                                                                                                     | `doc/providers/autra/README.md`, "Error Catalogue"                             |
| Worldline                                  | `errorId` + `errors[]` of `category`, `code`, `message`, `propertyName`                                                                                     | `doc/providers/worldline/README.md`, "Error Shape"                             |
| Azericard (signed)                         | an ordinary signed response: `ACTION=2` with an issuer `RC`, or `ACTION=3` with a negative `RC`                                                             | `doc/providers/azericard/README.md`, "ACTION and RC"                           |
| Azericard (missing field)                  | an HTML page with no `ACTION`, `RC` or signature                                                                                                            | `doc/providers/azericard/README.md`, "Error and Fault Scenarios"               |
| Tranzila (card API)                        | `error_code` + `message`: an integer at HTTP 200 for an application error, a string under the `Error` schema for `400`, `401`, `404` and `405`             | `doc/providers/tranzila/README.md`, "Error Shape"                              |
| Tranzila (Handshake V2)                    | `error_code` equal to the HTTP status + `message`                                                                                                           | `doc/providers/tranzila/README.md`, "Error Shape"                              |
| Tranzila (reports)                         | `error` + `message`                                                                                                                                         | `doc/providers/tranzila/README.md`, "Error Shape"                              |
| Tranzila (Hosted Fields)                   | `errors[]` of `code`, `param`, `message` beside `transaction_response` `null` and `response_hash`, at HTTP 200                                              | `doc/providers/tranzila/README.md`, "Hosted Fields"                            |
| Tranzila (payment page, frames, challenge) | an HTML page in this simulator's own words                                                                                                                  | `doc/providers/tranzila/README.md`, "Error Shape"                              |

A fault no route answered (an unserved address, an unanswered method, a failure nothing planned for) is not an
exception to this rule: the provider still decides the bytes. See [unanswered-requests.md](unanswered-requests.md).
