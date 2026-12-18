# Tranzila Simulator Contract

Tranzila's card API, 3-D Secure over the API, Handshake V2, the two transaction lookups, the DirectNG payment page and
Hosted Fields: what the vendor publishes and what this simulator answers on each route.

Each statement names its [evidence class](../../core/README.md#evidence-classes). The vendor script is the JavaScript at
`hf.tranzila.com`, and vendor correspondence is Tranzila's written answer to a merchant questionnaire. No live probe: no sandbox host, test terminal, self-serve credential or general test-card list is
published. Only the 3-D Secure test cards are.

| Question                                                                                   | Where                                                          |
|--------------------------------------------------------------------------------------------|----------------------------------------------------------------|
| How is a call signed, what does a nonce allow, which base URL does each host take, what happens to a NUL character? | [transport.md](transport.md)                |
| What does the trail withhold?                                                              | [Withheld from the Trail](#withheld-from-the-trail)            |
| What may a fixture carry, which personas does a run seed?                                  | [test-data.md](test-data.md)                                   |
| Which normalized status does a transaction take, what does each host answer on a failure?  | [status-and-errors.md](status-and-errors.md)                   |
| Where does Tranzila contradict itself, and which way does the simulator go?                | [vendor-contradictions.md](vendor-contradictions.md)           |
| Which compatibility checks run, and what do they miss?                                     | [Compatibility Checks](#compatibility-checks)                  |

## Routes

| Route                                                         | What the simulator does                                                                                       | Key deviations                                                                                           |
|---------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------|
| [`POST /v1/transaction/credit_card/create`](card-api.md)       | `debit`, `verify` (`verify_mode` `2`, `5`), `force`, `reversal`, `credit`, `cancel`. 3-D Secure on `activate_3ds=Y` | amount from `items` only. Discounts, exchange rates and `C` items refused. `sto`, `verify_mode` `6` and instalments refused |
| [`POST /v1/transaction/credit_card/3ds/complete`](3-d-secure.md#complete) | finishes a challenged 3-D Secure transaction by `track_id`                                          | challenge answer shape is a simulator decision                                                           |
| [`POST /v2/handshake/create`](duplicates-and-handshake.md#handshake-v2) | mints a `thtk` bound to terminal and `sum`, 20 minutes                                                 |                                                                                                          |
| [`POST /v1/transactions`](lookups.md)                          | lookup by `transaction_index` or date range                                                                   | amounts in minor units, as strings (inference)                                                           |
| [`GET`/`POST /tranzila/directng/{terminal}/iframenew.php`](payment-page.md) | the payer page: tranmodes `A`, `V`, `N`, `K`, `AK`, `VK`, `NK`. Browser return and notify          | the page is the simulator's own. Notify unsigned. Apple Pay and Google Pay are stand-in buttons and a simulator sheet |
| [`/tranzila/3ds/challenge/{track_id}`](3-d-secure.md#challenge-page) | the challenge page a 3-D Secure create answers in `challengeUrl`: a code, `555` passes                  | the page is the simulator's own. Its address is unpublished                                              |
| [`/tranzila/hf/...`](hosted-fields.md)                         | the simulator's own implementation of the `TzlaHostedFields` API, its frames and its process route           | `card_mask` keeps only the last four. Which refusal answers which code is a simulator decision. The notify uses the payment page's format |
| [`POST /tranzila/report/v1/transaction`](lookups.md)           | lookup by `transaction_index` or date range, amounts in minor units                                           | `ufields`, `dfields` refused                                                                             |
| everything in [Out of Scope](#out-of-scope)                    | **not served**                                                                                                |                                                                                                          |

The screens start a payment as a `debit` or a J5 directly, or open a payment page that waits for its payer. The payer
step on the page's own screen pays it or leaves it.

## Account Settings

| Setting                                  | Values (default first)                                                         | Meaning or choice                                                                                 |
|------------------------------------------|--------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| `terminalName`                           | required, `^[a-z][a-z0-9]{2,15}$` (simulator decision), unique in the run      | the `terminal_name` every create request carries. It must name the terminal the app key belongs to |
| `appKey`                                 | required, unique in the run                                                    | the `X-tranzila-api-app-key` a call names its account on                                          |
| `appSecret`                              | required. Secret: no read, screen or bundle carries it                         | the key the access token is an HMAC-SHA256 of. Never sent ([Authentication and Transport](transport.md#authentication-and-transport)) |
| `tranzila.access-token`                  | `AS_THE_AUTHENTICATION_PAGES_PUBLISH_IT`, `AS_THE_QUICKSTART_SIGNS_IT`         | the two published HMAC constructions ([Authentication and Transport](transport.md#authentication-and-transport)) |
| `tranzila.authentication`                | `THE_ACCESS_TOKEN_IS_VERIFIED`, `THE_ACCESS_TOKEN_IS_NOT_VERIFIED`             | simulator decision: permissive auth for local tests. The app key must still name the account      |
| `tranzila.verification-approval-code`    | `777`, `000`                                                                   | the published code table (`777`) and vendor correspondence (`000`) for an approved J2, J5 or page `K` |
| `tranzila.j5-validity`                   | `P7D`. An ISO-8601 duration above zero, at most 365 days, a whole number of microseconds | simulator decision: J5 hold validity is unpublished ("acquirer-defined", vendor correspondence)   |
| `webhook.retryPlan` (run `settings`)     | not declared: setting it is `422`                                              | notifies follow `simulator.webhook.retry-delays` ([provider settings](../../core/configuration.md#provider-settings)) |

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
| Hosted Fields scripts             | `https://hf.tranzila.com/assets/js/thostedf.js`, `.../hfields_depend/ops_controlfield.js` | read for the public API and wire shapes, not served                                        |
| Reports authentication            | `RP/authentication`                                                     | "Required Headers", "Generating a Valid Access Token"                                                     |
| Transaction Reports API           | `RP/tranzila-transaction-reports-api/gettransactions`                   | schema, examples                                                                                          |
| Track Transaction Data            | `RP/track-transaction-data/get-transaction-information`                 | schema, examples                                                                                          |
| Notify guides                     | `https://docs.tranzila.com/docs/vibe-coding/closing-an-order-in-base44-using-notify-page`, `.../tranzila-lovable-notify-page-guide` | notify encoding, acknowledgement, fields |

## Withheld from the Trail

Every trail row, and every answer the idempotency inspector keeps, withholds (`TranzilaFields`):

| Withheld                                                                                                         | Where                                                                                                                  |
|------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------|
| `X-tranzila-api-access-token`                                                                                    | every request's headers                                                                                                |
| `card_number`, `cvv`, `card_holder_id`, `myid`, `credit_card_number`, `card_holder_id_number`, `identity_number` | a field of a request, a page's return, a notify or a Hosted Fields answer's `transaction_response.user_form_data`. `card_number` and `card_holder_id` in an API answer's `original_request` |
| the card token: `TranzilaTK`, `transaction_result.token`, `transaction_response.token`                           | a page's return and notify, the API answer, the Hosted Fields answer                                                   |
| `transactions.credit_card_token`, `transactions.credit_card_owner_id`                                            | the lookups                                                                                                            |
| `challengeUrl`, `t3ds_data.xid`, `t3ds_data.cavv`                                                                | a 3-D Secure answer ([Create with 3-D Secure](3-d-secure.md#create-with-3-d-secure))                                    |

A `user_defined_fields` entry whose `name` is an identity name, in any case, has its `value` withheld from the request
row, from `original_request` in the response row and from the keyed exchange answer, and a duplicate check's
fingerprint does not read it. Every other entry's value stays readable.

## Compatibility Checks

`TranzilaCompatibilityChecks.all()` ([core rules](../../core/compatibility-checks.md)): a card API `debit`, a `credit`
of an unknown `reference_txn_id`, a wrong access token (card API, Handshake V2, report host), a handshake, a payment
page paid with the published card, a Hosted Fields charge and one without `thtk`, the two lookups, a report request
without `terminal_name`, a 3-D Secure frictionless failure and a completed challenge, and the audit trail. None checks
fixture or scenario creation, notify retries or idempotency (`DCdisable`).

## Out of Scope

Published and not served: STO / My Billing (`txn_type` `sto`, `verify_mode` `6`, `/v1/sto/*`, `/v2/sto/*`, page
`tranmode` `J`, `recur_*`), instalments (`payment_plan` / `cred_type` other than `1`), Bit, PayPal, MASAV, invoices,
EMV PinPad, payment requests (`/v1/pr/create`), the legacy CGI host `secure5.tranzila.com` and Dtran,
`direct.tranzila.com`, Handshake V1, `/v1/terminals/settings/fields/list`, Hosted Fields wallet and bank-transfer
charges (`chargeBit`, `chargeGpay`, `chargeBt`, `hfChargeApple`), Apple Pay and Google Pay outside the payment page
(native apps, the Apple Pay merchant validation and `apple_pay_token` schemas).
