# Provider Routes

What a provider owns on its own routes, from the request it parses to the bytes it answers. A request that reaches no
operation is in [unanswered-requests.md](unanswered-requests.md).

## Authentication runs in provider code

Authentication runs inside provider code, after the body is parsed and the operation is known. It cannot be a
pre-routing filter.

- Grow's credentials are multipart body fields, and differ per endpoint (`userId`+`pageCode`, `userId` only, or
  `pageCode` only). Whether credentials are checked before business rules varies by operation
  ([grow, Credentials per Endpoint](../providers/grow/transport-and-credentials.md#credentials-per-endpoint),
  [Invalid Credentials](../providers/grow/transport-and-credentials.md#invalid-credentials)).
- Azericard's `P_SIGN` covers operation-specific fields in an order set per operation, with length prefixes, and the
  algorithm is set per terminal. The operation is the body field `TRTYPE`
  ([azericard, Signature Field Order](../providers/azericard/signing.md#signature-field-order)).

## The provider resolves the operation

The operation is not derivable from method and path, so resolving it belongs to the provider and may need the parsed
body. Azericard's `POST /cgi-bin/cgi_link` carries authorization, pre-authorization, completion, reversal and status,
selected by `TRTYPE` `0`/`1`, `21`, `22`/`24` and `90`; `POST /token/cgi_link` multiplexes card storage, stored-card
payments, holds, and the completion and reversal of a hold
([azericard, Routes and Response Formats](../providers/azericard/README.md#routes-and-response-formats)).

## Test-run resolution can read the body

Rule 3 of resolution (credential binding) reads body fields: Grow's `userId`/`pageCode` and Azericard's `TERMINAL`. An
ambiguous resolution is `UNKNOWN`, so resolution must see every candidate before it chooses
([test-run resolution](../core/test-runs.md#test-run-resolution)).

## Route aliases

A route alias routes before the body is read, and supplies a candidate rather than a verdict.

- Rule 2 (route alias) is decided from the host and path, in a filter, before a handler is chosen. The filter rewrites
  the path and records the URL that was called.
- The filter adds one `TestRunCandidates` at the `ROUTE_ALIAS` rung. `TestRunResolution.of` still decides after the body
  is parsed: the header beats the alias, and the alias beats credentials.
- The filter never authenticates. The provider checks an aliased request against the accounts of that run.
- An alias `to` may not point inside `/__simulator`, `/ui` or `/actuator`, and requests to those paths are never looked
  up.
- An alias may be bound from the bare root `/` of a host and is resolved there, because `/` is not in
  `RESERVED_FOR_THIS_SIMULATOR` (inference: `RouteAliasGrammar.keyOf` refuses no path, and only the alias filter's early
  return skips a reserved namespace).
- A bound URL is unique across the whole simulator (the `simulator_route_alias` primary key). A second claim gets `422`.
  Only `DELETE /__simulator/{provider}/config/route-aliases` releases one.

## The outcome is in the body, not the HTTP status

Shared code must not derive success, failure or processing from the HTTP status of a provider response. Example: Grow
answers HTTP 200 for every outcome, credential failures included, with `status=1` or `status != 1` plus `err`
([grow, Response Envelope](../providers/grow/transport-and-credentials.md#response-envelope)). Each provider file says
where its outcome lives.

## A provider renders its own bytes

Provider response bodies are bytes, not shared-serialized DTOs: shared code does not choose the content type, the field
names or the serializer. Example: Azericard serves XML under `text/html` for every operation except `TRTYPE=90`, which is
JSON, with different field names (`intref` against `intRef`); values must reach the merchant exactly as signed
([azericard, Routes and Response Formats](../providers/azericard/README.md#routes-and-response-formats)).

## Error shapes are per provider

Provider routes share no exception handler and no error body, because each provider has its own error shapes, some more
than one. Example: Tranzila answers its card API with `error_code` + `message`, Handshake V2 with `error_code` equal to
the HTTP status, its reports with `error` + `message`, and Hosted Fields with `errors[]` at HTTP 200
([tranzila, Error Shape](../providers/tranzila/status-and-errors.md#error-shape),
[Errors](../providers/tranzila/hosted-fields.md#errors)). Each provider's errors file holds its shapes. Provider routes
never return simulator-native payloads ([ui, Route separation](../ui/README.md#route-separation)).

A fault no route answered is not an exception: the provider still decides the bytes
([unanswered-requests.md](unanswered-requests.md)).

## Request and response keys are separate constants

Keep request and response key constants in separate classes that never reference each other (`GrowFields`,
`GrowResponseFields`), so renaming a request field cannot rename a response key. Envelope keys, contract-check
expectations and database column names stay literals.
