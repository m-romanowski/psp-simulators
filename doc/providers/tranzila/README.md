# Tranzila Simulator Contract

Tranzila's card API, 3-D Secure over the API, Handshake V2, the two transaction lookups, the DirectNG payment page and
Hosted Fields: what the vendor publishes and what this simulator answers on each route.

Each statement names its evidence class ([Evidence Classes](../../core/README.md#evidence-classes)): published rule,
published example, published schema (the OpenAPI YAML behind a reference page), vendor script (Tranzila's own
JavaScript at `hf.tranzila.com`), vendor correspondence (Tranzila's written answer to a merchant questionnaire, not
documentation, the weakest class), inference, simulator decision. No live probe: no sandbox host, test terminal,
self-serve credential or general test-card list is published; only the 3-D Secure test cards are.

| Question                                                        | Where                                                          |
|-----------------------------------------------------------------|----------------------------------------------------------------|
| How is a call signed; what does a nonce allow?                  | [Authentication and Transport](#authentication-and-transport)  |
| Which base URL does each host take; where does the payer post?  | [Hosts and Paths](#hosts-and-paths)                            |
| What happens to a NUL character; what does the trail withhold?  | [NUL Characters](#nul-characters), [Withheld from the Trail](#withheld-from-the-trail) |
| What may a fixture carry; which personas does a run seed?      | [Fixtures](#fixtures), [Seeded Personas](#seeded-personas)     |
| Which normalized status does a transaction take; what does each host answer on a failure? | [status-and-errors.md](status-and-errors.md) |
| Where does Tranzila contradict itself, and which way does the simulator go? | [vendor-contradictions.md](vendor-contradictions.md) |

Every route links its file in [Routes](#routes).

## Routes

| Route                                                         | What the simulator does                                                                                       | Key deviations                                                                                           |
|---------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------|
| [`POST /v1/transaction/credit_card/create`](card-api.md)       | `debit`, `verify` (`verify_mode` `2`, `5`), `force`, `reversal`, `credit`, `cancel`; 3-D Secure on `activate_3ds=Y` | amount from `items` only; discounts, exchange rates and `C` items refused; `sto`, `verify_mode` `6` and instalments refused |
| [`POST /v1/transaction/credit_card/3ds/complete`](3-d-secure.md#complete) | finishes a challenged 3-D Secure transaction by `track_id`                                          | challenge answer shape is a simulator decision                                                           |
| [`POST /v2/handshake/create`](duplicates-and-handshake.md#handshake-v2) | mints a `thtk` bound to terminal and `sum`, 20 minutes                                                 |                                                                                                          |
| [`POST /v1/transactions`](lookups.md)                          | lookup by `transaction_index` or date range                                                                   | amounts in minor units, as strings (inference)                                                           |
| [`GET`/`POST /tranzila/directng/{terminal}/iframenew.php`](payment-page.md) | the payer page: tranmodes `A`, `V`, `N`, `K`, `AK`, `VK`, `NK`; browser return and notify          | the page is the simulator's own; notify unsigned; Apple Pay and Google Pay are stand-in buttons and a simulator sheet |
| [`/tranzila/3ds/challenge/{track_id}`](3-d-secure.md#challenge-page) | the challenge page a 3-D Secure create answers in `challengeUrl`: a code, `555` passes                  | the page is the simulator's own; its address is unpublished                                              |
| [`/tranzila/hf/...`](hosted-fields.md)                         | the simulator's own implementation of the `TzlaHostedFields` API, its frames and its process route           | `card_mask` keeps only the last four; which refusal answers which code is a simulator decision; the notify uses the payment page's format |
| [`POST /tranzila/report/v1/transaction`](lookups.md)           | lookup by `transaction_index` or date range, amounts in minor units                                           | `ufields`, `dfields` refused                                                                             |
| everything in [Out of Scope](#out-of-scope)                    | **not served**                                                                                                |                                                                                                          |

The screens start a payment as a `debit` or a J5 directly, or open a payment page that waits for its payer; the payer
step on the page's own screen pays it or leaves it.

## Account Settings

| Setting                                  | Values (default first)                                                         | Meaning or choice                                                                                 |
|------------------------------------------|--------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| `terminalName`                           | required; `^[a-z][a-z0-9]{2,15}$` (simulator decision); unique in the run      | the `terminal_name` every create request carries; it must name the terminal the app key belongs to |
| `appKey`                                 | required; unique in the run                                                    | the `X-tranzila-api-app-key` a call names its account on                                          |
| `appSecret`                              | required; secret: no read, screen or bundle carries it                         | the key the access token is an HMAC-SHA256 of; never sent ([Authentication and Transport](#authentication-and-transport)) |
| `tranzila.access-token`                  | `AS_THE_AUTHENTICATION_PAGES_PUBLISH_IT`, `AS_THE_QUICKSTART_SIGNS_IT`         | the two published HMAC constructions ([Authentication and Transport](#authentication-and-transport)) |
| `tranzila.authentication`                | `THE_ACCESS_TOKEN_IS_VERIFIED`, `THE_ACCESS_TOKEN_IS_NOT_VERIFIED`             | simulator decision: permissive auth for local tests; the app key must still name the account      |
| `tranzila.verification-approval-code`    | `777`, `000`                                                                   | the published code table (`777`) and vendor correspondence (`000`) for an approved J2, J5 or page `K` |
| `tranzila.j5-validity`                   | `P7D`; an ISO-8601 duration above zero, at most 365 days, a whole number of microseconds | simulator decision: J5 hold validity is unpublished ("acquirer-defined", vendor correspondence)   |

## Sources

`PB/` is `https://docs.tranzila.com/docs/payments-and-billing/`, `RP/` is `https://docs.tranzila.com/docs/reports/`.
Section names are Tranzila's. Where the two card API pages disagree, the visible Transactions API page governs.

| Page                              | URL                                                                     | Sections used                                                                                             |
|-----------------------------------|-------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| Tranzila Transactions API         | `PB/tranzila-transactions-api-1/create-a-credit-card-transaction`       | "Recommended Integration Workflow", "Transaction Types (`txn_type`)", "Prevent Duplicate Transactions (`DCdisable`)", "Card Entry Mode", "Installments", "Code Examples", schema |
| Tranzila API (hidden, in sitemap) | `PB/tranzila-api/create-a-credit-card-transaction`                      | examples and schema, contradictions only                                                                   |
| Authentication                    | `PB/authentication`                                                     | header table, "Create a Valid Access Token"                                                               |
| Quickstart                        | `https://docs.tranzila.com/docs/quickstart`                             | "Create a payment request" (signing only)                                                                 |
| Transaction Response Codes        | `PB/transaction-response-codes`                                         | tabs "SHVA Errors (English)", "שגיאות שב"א (Hebrew)", "3DS Errors (English)"                               |
| Tranzila Api 3DS                  | `PB/tranzila-api-3ds/create`, `PB/tranzila-api-3ds/complete`            | "3DS Process", schema, complete example                                                                   |
| Handshake V2                      | `PB/handshake-v2/createhandshakev2`                                     | schema, examples                                                                                          |
| Iframe Integration new DirectNG   | `PB/iframe-integration-directng`                                        | "Base URL", "Data Transfer Methods", "Receiving the Response", "Key Response Fields", "Data Retrieval", "iframe parameters table", "Add Digital wallets Payment Options", "Apple Pay", "Google Pay", "Notify Url", "Preventing Duplicate Transactions" (DCdisable, Handshake) |
| Iframe Integration (legacy)       | `PB/iframe-integration`                                                 | iframe parameters table (tranmode combinations), Dtran, "Apple Pay", "Google Pay"                          |
| Apple Pay Integration via Iframe  | `PB/apple-pay-iframe`                                                   | "Iframe Parameters", "How It Works", "Transaction Processing", "API Charging After J5 Verification"        |
| Hosted Fields                     | `PB/hosted-fields`                                                      | "Getting started", "Using TzlaHostedFields.create method", "Using Submit Handler", "3DS TRANSACTIONS", "Test Credit Card Numbers for 3DS", "Request Keys", "Response Keys", "Response Examples", "Error Messages", "Response Hash" |
| Hosted Fields scripts             | `https://hf.tranzila.com/assets/js/thostedf.js`, `.../hfields_depend/ops_controlfield.js` | read for the public API and wire shapes; not served                                        |
| Reports authentication            | `RP/authentication`                                                     | "Required Headers", "Generating a Valid Access Token"                                                     |
| Transaction Reports API           | `RP/tranzila-transaction-reports-api/gettransactions`                   | schema, examples                                                                                          |
| Track Transaction Data            | `RP/track-transaction-data/get-transaction-information`                 | schema, examples                                                                                          |
| Notify guides                     | `https://docs.tranzila.com/docs/vibe-coding/closing-an-order-in-base44-using-notify-page`, `.../tranzila-lovable-notify-page-guide` | notify encoding, acknowledgement, fields |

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
  the page or challenge it found, with `OBJECT_CORRELATION`. A page or challenge no run holds, or a page named under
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

## Withheld from the Trail

- The identity names `card_number`, `cvv`, `card_holder_id`, `myid`, `credit_card_number`, `card_holder_id_number` and
  `identity_number` are withheld wherever one appears as a field of any trail row: a request, a page's return, a Hosted
  Fields answer's `user_form_data`, or a notify. A notify's row also withholds `TranzilaTK`.
- A `user_defined_fields` entry whose `name` is an identity name, in any case, has its `value` withheld from the
  request row, from `original_request` in the response row and from the keyed exchange answer, and a duplicate check's
  fingerprint does not read it; every other entry's value stays readable.
- The lookups' `transactions.credit_card_token` and `transactions.credit_card_owner_id` are withheld.

## Fixtures

`providerIds.token` is required: the value a request sends as `card_number` in place of the card number, letters and
digits, 8 to 19 of them, at least one a letter. `customerId` and `paymentMethodId` are refused. Only `type` `card` with
card facts is accepted, and `brand` must be one of the payment page's six card types (`TranzilaFixtureCards`; core
rules: [Fixtures](../../core/fixtures-and-personas.md#fixtures)).

## Seeded Personas

One persona per intent, each seeding one card fixture (`TranzilaPersonas`). Core rules:
[Seeded Personas](../../core/fixtures-and-personas.md#seeded-personas).

| Intent                                      | Persona                                     | Preset                            | What a tester gets                                                                                                  |
|---------------------------------------------|---------------------------------------------|-----------------------------------|---------------------------------------------------------------------------------------------------------------------|
| `a-saved-card-that-succeeds`                | `tranzila-token-that-is-forced`             | `preauth-success-capture-success` | "A token this run will hold with a J5 and force."                                                                   |
| `a-saved-card-that-is-declined`             | `tranzila-token-whose-force-is-declined`    | `preauth-success-capture-decline` | "A token this run will hold with a J5 and then decline 004 on the force."                                           |
| `a-saved-card-whose-capture-answer-is-lost` | `tranzila-token-whose-force-answer-is-lost` | `capture-accepted-response-lost`  | "A token whose force this run drops the connection on, so the caller never learns whether the money moved."        |

Every persona's fixture: alias = persona name, owner `a-card-holder-tranzila-holds-a-token-for`, type `card`, `visa`,
`last4` `4245`, expiry `07/2030`, funding `unpublished`, "because tranzila publishes none". The card facts are "the
published create example's, a Visa ending 4245". `providerIds.token` is minted "the way an approved transaction of this
simulator mints one: a letter, fourteen hexadecimal characters and the card's last four digits, the way the Hosted
Fields response example's token ends in the last four digits it answers" (`TranzilaPersonas.HOW_A_TOKEN_IS_MINTED`,
`TranzilaIdentifiers.aTokenFor`).

## Out of Scope

Published and not served: STO / My Billing (`txn_type` `sto`, `verify_mode` `6`, `/v1/sto/*`, `/v2/sto/*`, page
`tranmode` `J`, `recur_*`), instalments (`payment_plan` / `cred_type` other than `1`), Bit, PayPal, MASAV, invoices,
EMV PinPad, payment requests (`/v1/pr/create`), the legacy CGI host `secure5.tranzila.com` and Dtran,
`direct.tranzila.com`, Handshake V1, `/v1/terminals/settings/fields/list`, Hosted Fields wallet and bank-transfer
charges (`chargeBit`, `chargeGpay`, `chargeBt`, `hfChargeApple`), Apple Pay and Google Pay outside the payment page
(native apps, the Apple Pay merchant validation and `apple_pay_token` schemas).
