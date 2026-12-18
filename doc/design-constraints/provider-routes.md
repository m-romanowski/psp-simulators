# Provider Routes

What a provider owns on its own routes, from the request it parses to the bytes it answers. A request that reaches no
operation is in [unanswered-requests.md](unanswered-requests.md).

## Authentication runs in provider code

Authentication runs inside provider code, after the body is parsed and the operation is known. It cannot be a
pre-routing filter.

- Grow's credentials are multipart body fields that differ per endpoint, and whether they are checked before business
  rules varies by operation
  ([grow, Credentials per Endpoint](../providers/grow/transport-and-credentials.md#credentials-per-endpoint),
  [Invalid Credentials](../providers/grow/transport-and-credentials.md#invalid-credentials)).
- Azericard's `P_SIGN` covers fields in an order set per operation, which is the body field `TRTYPE`
  ([azericard, Signature Field Order](../providers/azericard/signing.md#signature-field-order)), with length prefixes
  and an algorithm set per terminal
  ([Authentication, Signing and Transport](../providers/azericard/signing.md#authentication-signing-and-transport)).

## The provider resolves the operation

The operation is not derivable from method and path, so resolving it belongs to the provider and may need the parsed
body. Example: Azericard carries several operations on one `POST` address, selected by the body field `TRTYPE`
([azericard, Routes and Response Formats](../providers/azericard/README.md#routes-and-response-formats)).

## Test-run resolution can read the body

Rule 3 of resolution (credential binding) reads body fields, for example Azericard's `TERMINAL`. An ambiguous
resolution is `UNKNOWN`, so resolution must see every candidate before it chooses
([test-run resolution](../core/test-runs.md#test-run-resolution)).

## Route aliases

A route alias routes before the body is read, and supplies a candidate rather than a verdict.

- Rule 2 (route alias) is decided from the host and path, in a filter, before a handler is chosen. The filter rewrites
  the path and records the URL that was called.
- The filter adds one `TestRunCandidates` at the `ROUTE_ALIAS` rung. `TestRunResolution.of` still decides after the body
  is parsed: the header beats the alias, and the alias beats credentials.
- The filter never authenticates. The provider checks an aliased request against the accounts of that run.
- Requests to `/__simulator`, `/ui` and `/actuator` are never looked up. An alias may be bound from the bare root `/`
  of a host and is resolved there, because `/` is not in `RESERVED_FOR_THIS_SIMULATOR` (inference:
  `RouteAliasGrammar.keyOf` refuses no path, and only the alias filter's early return skips a reserved namespace).
- Grammar, uniqueness and release: [core, Route aliases](../core/test-runs.md#route-aliases).

## The outcome is in the body, not the HTTP status

Shared code must not derive success, failure or processing from the HTTP status of a provider response. Example: Grow
answers HTTP 200 for every outcome, credential failures included
([grow, Authentication and Transport](../providers/grow/transport-and-credentials.md#authentication-and-transport),
[Invalid Credentials](../providers/grow/transport-and-credentials.md#invalid-credentials)). Each provider file says
where its outcome lives.

## A provider renders its own bytes

Provider response bodies are bytes, not shared-serialized DTOs: shared code does not choose the content type, the field
names or the serializer. Example: Azericard answers XML under `text/html` and, for one operation, JSON with different
field names, and values must reach the merchant exactly as signed
([azericard, Routes and Response Formats](../providers/azericard/README.md#routes-and-response-formats)).

## Error shapes are per provider

Provider routes share no exception handler and no error body, because each provider has its own error shapes, some more
than one. Example: Tranzila answers several error shapes across its APIs, one of them `errors[]` at HTTP 200
([tranzila, Error Shape](../providers/tranzila/status-and-errors.md#error-shape),
[Errors](../providers/tranzila/hosted-fields.md#errors)). Each provider's errors file holds its shapes. Provider routes
never return simulator-native payloads ([ui, Route separation](../ui/README.md#route-separation)).

A fault no route answered is still answered per namespace, never by a shared body
([unanswered-requests.md](unanswered-requests.md)).

## Request and response keys are separate constants

Keep request and response key constants in separate classes that never reference each other (`GrowFields`,
`GrowResponseFields`), so renaming a request field cannot rename a response key. Envelope keys, contract-check
expectations and database column names stay literals.
