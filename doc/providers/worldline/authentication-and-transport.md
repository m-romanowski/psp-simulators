# Worldline Authentication and Transport

Signing, credential checks and idempotency for every Worldline route. Index: [README.md](README.md).

## Endpoints

- Published rule, "Environments and endpoints": test `https://payment.preprod.direct.worldline-solutions.com/`,
  production `https://payment.direct.worldline-solutions.com/`, each "(Generic European endpoint)". Base URL and
  merchant id are configurable.
- **Simulator decision:** `merchantId` must be one path segment, carrying no `/`, `?` or `#`, because the simulator puts
  it in the path and a value carrying one would address a route other than the one it named. Worldline publishes no
  shape for a `merchantId` anywhere.

## Request Signing

- Authorization header (published rule, "Build authorisation header"):
  `Authorization: GCS v1HMAC:<your-api-key>:<base64-encoded-signature>`.
- JSON bodies. `Content-Type: application/json` with a body; **the empty string** without one: "For requests without a
  body, set Content-Type to an empty string . Do not omit or set to null ." The content type is line two of the signed
  string.
- `Date` is RFC 1123 UTC and "Must be identical for both request header and the string-to-hash". `x-gcs-date` when
  signed as a canonical header.
- "Our platform will reject requests with a timestamp older than 5 minutes." The simulator enforces five minutes.

Canonical string (published rule, "Build signature subject (create string-to-hash)"), each element terminated by `\n`:

```
{HTTP_METHOD}\n
{Content-Type}\n
{Date}\n
{canonical-x-gcs-header-1}\n
{canonical-x-gcs-header-N}\n
{request-path}\n
```

then "Hash the signature subject (string-to-hash) using HMAC-SHA256 (UTF-8 encoding) with your API Secret . Then
Base64-encode the resulting signature".

Canonical header normalisation (published rule, "Prepare canonical headers"): "Lowercase the header key.", "Trim
leading/trailing whitespace from the header value.", "Collapse any internal whitespace runs in the header value to a
single space.", "Format each header key-value pair as {lowercased-key}:{normalized-value} .", "Sort the canonical
key-value pairs alphabetically by key." Only `x-gcs-*` headers participate, and "If you include any x-gcs-* header in
the signature subject, make sure to add it in the actual request."

`X-GCS-Authentication-Token` is named on no Direct page; the simulator only redacts it from the audit trail.

## Credential Checks

- The simulator verifies the signature by default, so a client whose signing is wrong finds out here.
- `worldline.authentication` set to `THE_SIGNATURE_IS_NOT_VERIFIED` leaves the signature and the `Date` unchecked while
  the `apiKey` must still name the account. Worldline publishes no such mode; it is this simulator's own. The two values
  and the reason for the second are `WorldlineAuthentication.WHY_THERE_ARE_TWO`.
- Each refusal below is `403`, not `401` (`401` is not a published status), with `errors.id`
  `ACCESS_TO_MERCHANT_NOT_ALLOWED` (published example, "Error Notifications", for a credential or account mismatch) and
  no `errorCode` ([Simulator Decisions](errors.md#simulator-decisions)):
  - an unknown API key, or a `merchantId` whose account does not hold that key,
  - an `Authorization` header not in the published scheme,
  - a missing or unparsable `Date`, or one older than five minutes,
  - a signature that does not match.

## Signing Contradictions

| Contradiction                         | Publication A                                                                                                                                              | Publication B                                                                                                                                                           | Simulator                                                     |
|---------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------|
| path version in the signed string     | `v2`: "The major versions of our APIs are indicated in the URLs (e.g., v2)"; property table: "including the API version and your merchantId i.e. "/v2/merchantId/hostedcheckouts""; every schema path | `v1`: the manual-authentication worked examples end `/v1/{merchantId}/payments\n` and `/v1/{merchantId}/payments/{paymentId}\n`; the schema itself is served from `/v1/` | `worldline.signed-path-version`; routes `v2` under both      |

## Idempotency

Published rule, "Implement Idempotent Requests" and "Possible outcomes of idempotent requests":

- a completed request repeated under the same key is **replayed, even with a different payload**: "Our server will
  respond with the same outcome as the original request, even with different payloads. Updates related to the
  operation, such as payment status, may still occur.",
- `409` means still running: "A response with an HTTP status code of 409 (Conflict) will indicate that the request is
  currently being processed.",
- the key "Has a maximum length of 40 characters." and "Should be ASCII compliant and not support UTF-8.",
- "Do not use the same key twice within the idempotence period (at least 24 hours).",
- a repeat carries `X-GCS-Idempotence-Request-Timestamp`, "the timestamp of the initial request in milliseconds since
  January 1st, 1970 00:00:00 UTC",
- supported on `CreatePayment`, `CancelPayment`, `RefundPayment`, `CapturePayment`, `CompletePayment`, `CreatePayout`,
  `SubsequentPayment`; on any other call the key is ignored (Java SDK),
- `aPIError.retriable` (published schema): "the same request can safely be sent again with a new idempotence key", so a
  retriable failure is retried under a **new** key.

The header name is published two ways:

| Contradiction                         | Publication A                                                                                                                                              | Publication B                                                                                                                                                           | Simulator                                                     |
|---------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------|
| idempotence-key header name           | `X-GCS-Idempotence-Key` ("Supported Methods": "Using universally unique identifiers (UUIDs) for generating the X-GCS-Idempotence-Key , minimising the risk of key collisions."; Java SDK: "The SDK will send an X-GCS-Idempotence-Key header") | `X-GCS-Idempotency-Key`, canonicalised `x-gcs-idempotency-key`, in the manual-authentication table and all six language samples                                        | both read; both with different values refused, because no precedence is published |

Simulator:

- A key over 40 characters, a key outside ASCII, or both spellings with different values is `400` `INVALID_VALUE`
  naming the header.
- A key is held for the whole test run, per account, and does not expire. It is not scoped to the operation: a key
  reused on another operation is answered from the stored answer.
- A request whose outcome is `UNKNOWN` releases its key, so a retry under the same key runs again.
- A repeat while the first request runs is `409` ([Simulator Decisions](errors.md#simulator-decisions)).
- Key roles on the [idempotency inspector](../../core/audit-trail.md#idempotency-inspector)
  (`WorldlineKeyMechanisms.MECHANISMS`): the idempotence key header, in both spellings, is a true idempotency key, and
  `payment.id` in the path, a new one per operation, is a correlation key. There is no duplicate-detection and no
  current-state key.
