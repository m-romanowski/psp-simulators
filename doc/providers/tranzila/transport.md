# Tranzila Transport

Index: [README.md](README.md).

## Hosts and Paths

| Vendor host                      | Served at                                  | Evidence                                                                                 |
|----------------------------------|--------------------------------------------|------------------------------------------------------------------------------------------|
| `https://api.tranzila.com`       | the root, at the vendor's own paths        | published schema (`servers` `https://api.tranzila.com/v1`, `/v2`)                         |
| `https://directng.tranzila.com`  | `/tranzila/directng`                       | published rule ("Base URL"); `direct.tranzila.com` is "Legacy Deprecated"                 |
| `https://hf.tranzila.com`        | `/tranzila/hf`                             | published rule ("Getting started")                                                       |
| `https://report.tranzila.com`    | `/tranzila/report`                         | published schema                                                                         |

- Simulator decision: the three non-API hosts sit under a prefix because the payment page's first path segment is the
  terminal name, which at the root would shadow every other route.
- The 3-D Secure challenge page is served under `/tranzila/3ds`, an address of this simulator, because Tranzila
  publishes only that its address arrives in `challengeUrl`.
- The pairing screen publishes one base URL per host: `TRANZILA_API_BASE_URL` (`/v1`), `TRANZILA_API_V2_BASE_URL`
  (`/v2`), `TRANZILA_DIRECTNG_BASE_URL` (`/tranzila/directng`), `TRANZILA_HF_BASE_URL` (`/tranzila/hf`),
  `TRANZILA_REPORT_BASE_URL` (`/tranzila/report`). [Route aliases](../../core/test-runs.md#route-aliases)
  map the vendor's absolute URLs.
- Payer routes of the simulator's page, not vendor addresses: `/tranzila/directng/{terminal}/payer/{pageId}` takes the
  payer's submission, and a `GET` there shows the waiting page again;
  `/tranzila/directng/{terminal}/payer/{pageId}/wallet/{wallet}` is the stand-in wallet sheet
  ([Apple Pay and Google Pay](payment-page.md#apple-pay-and-google-pay)).
- A `POST` to the payer's route or to the challenge page is recorded as an inbound and an outbound row under the run of
  the page or challenge it found, with `OBJECT_CORRELATION` (built by `TranzilaDirectNg` and `TranzilaHostedFields`
  themselves; the challenge page uses `WhereAPayerPageIsRecorded`). A page or challenge no run holds, or a page named under
  another terminal, is recorded the same way, `404` naming no object, under the run its `testRunId` query parameter
  names, or `UNKNOWN`, with no rule. A `GET` of the payer's route, the wallet sheet or the challenge page is not
  recorded, as on every other payer page, because it changes nothing.
- At the root, Tranzila claims `/v1/transaction`, `/v1/transactions` (lookups) and the one route `/v2/handshake/create`. The
  deeper of two overlapping namespaces answers the faults under it
  ([nested and contested namespaces](../../design-constraints/unanswered-requests.md#nested-and-contested-namespaces),
  `ProviderWireRoutes.theDeepestClaimOn`): tranzila answers an unknown address under `/v2/handshake/create` or a wrong
  method on it ([Error Shape](status-and-errors.md#error-shape)); anything else under `/v2`, a worldline merchant named
  `handshake` included, is worldline's.

## Authentication and Transport

Four headers on every `api.tranzila.com` and `report.tranzila.com` call (published rule, `PB/authentication` header
table; published schema, `required: true`): `X-tranzila-api-app-key`, `X-tranzila-api-request-time`,
`X-tranzila-api-nonce`, `X-tranzila-api-access-token`. Bodies are `application/json`.

| Element        | Published                                                                                                                         | Simulator                                                                                  |
|----------------|-----------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| access token   | "hash_hmac using 'sha256' on application key with secret + request-time + nonce" (published rule); PHP `hash_hmac('sha256', $appKey, $secret . $time . $nonce)` (published example); `RP/authentication`: "message: app_key, key: secret + timestamp + nonce", "Output must be hex-encoded" | default construction                                                                       |
| quickstart     | `printf "%s%s%s" "$TRANZILA_APP_KEY" "$REQUEST_TIME" "$NONCE" \| openssl dgst -sha256 -hmac "$TRANZILA_APP_SECRET" -binary \| xxd -p -c 256`: message app key + time + nonce, key the secret; `REQUEST_TIME=$(date +%s%3N)` (published example) | `AS_THE_QUICKSTART_SIGNS_IT`: that construction, request time in milliseconds              |
| hex case       | Handshake V2: "Result must be a lowercase hex string" (published schema); the .NET sample emits `ToString("X2")`, uppercase (published example) | compared case-insensitively                                                                |
| request time   | "Unix format (integer counting seconds…)" (published rule); reports: "Must be within a few minutes of server time" (published schema) | simulator decision: an integer of at most 15 digits, ±5 minutes on the run clock, because "a few minutes" is the only bound published |
| nonce          | "A 40 bytes NONCE – unique random string" (published rule); PHP `bin2hex(random_bytes(40)) //actually 80 characters string`; quickstart `openssl rand -hex 20`; reports: "80-character random hexadecimal string generated fresh for each session" and "Generate once and reuse"; Handshake V2: "The nonce is unique per request" | any non-empty value; reuse per host, below                                                |
| secret         | "you cannot call Tranzila API from within web client application" (published rule)                                                | the account's secret; never answered back                                                  |

Nonce reuse:

- On `api.tranzila.com` a nonce is remembered per account for 10 minutes on the run clock, twice the request-time
  tolerance, so a signature cannot be replayed while its request time is still accepted. Reuse is refused `20000`,
  because the auth page says the token "prevent[s] processing of the same request more than once".
- The nonce is spent only once the token verifies, so a wrong token does not spend it.
- On `report.tranzila.com` reuse is accepted, because that host's own header says "Generate once and reuse".

`THE_ACCESS_TOKEN_IS_NOT_VERIFIED` leaves the token, request time and nonce unchecked; the app key must still name the
account. Tranzila publishes no such mode.

## NUL Characters

Tranzila publishes no answer for an unusable value; the simulator chose these:

- A terminal, handshake or `track_id` holding a NUL character is answered as one the route does not know.
- A parameter the page or Hosted Fields validate (`sum`, `currency`, `tranmode`, `cred_type`, an address,
  `notify_url`) answers its own refusal.
- On create, any `DCdisable` entry holding a NUL is answered `22103`, and `items[].name`, `items[].type` or a
  `user_defined_fields` name or value `20004` naming the field.
- The page and Hosted Fields read the first `DCdisable`. One holding a NUL is answered "Invalid DCdisable" on the page and
  `22103` on Hosted Fields.
- A page parameter kept with the transaction is answered "Illegal Operation 912791" naming it, on a `tranmode` that
  records one. A Hosted Fields form field kept with the transaction is answered `912791` under `user_form_data`.
- Display and setting parameters, identity parameters, the Hosted Fields keys not kept (`pdesc`, `json_purchase_data`,
  `force_*`) and a kept parameter of a `tranmode=K` page are accepted as sent.
