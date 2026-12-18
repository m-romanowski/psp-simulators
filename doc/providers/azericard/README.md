# Azericard Simulator Contract

Each statement names its evidence class ([evidence classes](../../core/README.md#evidence-classes)): published rule,
published example, live probe, vendor correspondence, inference or simulator decision.

| Question                                                                     | File                                           |
|------------------------------------------------------------------------------|------------------------------------------------|
| How is `P_SIGN` computed, over which fields in which order, with which keys? | [signing.md](signing.md)                       |
| What does a field mean, how long may it be, which identifiers exist, which keys does the idempotency inspector show? | [fields.md](fields.md) |
| `ACTION` and `RC`, normalized states, error and fault scenarios              | [results-and-errors.md](results-and-errors.md) |
| Test cards, test terminals, published keys, fixtures, seeded personas        | [test-data.md](test-data.md)                   |

## Routes and Response Formats

Published routes: `POST https://testmpi.3dsecure.az/cgi-bin/cgi_link` (authorization, pre-authorization, completion,
online and offline reversal, status, and the S2S, GooglePay and ApplePay variants), `POST
https://testmpi.3dsecure.az/token/cgi_link` (card storage, stored-card, CIT and MIT payments, and per vendor
correspondence MIT holds, completion and reversal), and `POST <BACKREF>` (the callback). No production host is
published. The base URL is configurable.

| Route                                    | What the simulator does                                                                                                                                                                                                                                                 | Key deviations                                                                                                                           |
|------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------|
| [`POST /cgi-bin/cgi_link` `TRTYPE=0/1`](payments.md#authorization-and-pre-authorization) | with the §2.3 card fields: verifies `P_SIGN`, claims the order trace, authorizes, XML under `text/html`. Without them: the same checks, then the [payer page](payer-page.md)                                                                                            | the response `P_SIGN` order is a simulator decision, the amount signed is never fee-adjusted                                             |
| [`POST /cgi-bin/cgi_link` `TRTYPE=21`](payments.md#sales-completion) | completes a hold, in full or in part                                                                                                                                                                                                                                    | partial completion closes the authorization unless `azericard.partial-completion` says otherwise, MAC always required                    |
| [`POST /cgi-bin/cgi_link` `TRTYPE=22/24`](payments.md#reversal) | releases a hold in full, or partly with `22`, reverses completed money in full                                                                                                                                                                                          | resulting states: [Status and Decision Mapping](results-and-errors.md#status-and-decision-mapping)                                        |
| [`POST /cgi-bin/cgi_link` `TRTYPE=90`](payments.md#transaction-status) | status inquiry, JSON under `application/json; charset=UTF-8`                                                                                                                                                                                                            | the success keys beyond the observed refusal are the simulator's own, `-5` and `-6` are invented codes                                   |
| [`POST /token/cgi_link`](stored-cards.md) | card save (`TOKEN_ACTION=REGISTER`, `MERCH_TRAN_STATE=S`, payer page unless the §2.3 card fields are sent), stored-card payment (`TOKEN`) and MIT unscheduled payment/hold (`MERCH_TRAN_STATE=M`, `TRTYPE=1/0`). Queues the `BACKREF` callback. With the §2.3 card fields or a `TOKEN` and no target of the terminal's account, it still authorizes and the callback is undeliverable | signed with the `TRTYPE=0/1` order, CIT (`C`) payment refused, MIT scheduled payment (`TRTYPE=185`) not served                           |
| [`POST /token/cgi_link` `TRTYPE=21/22/24`](payments.md#sales-completion) | completion and reversal of a hold, using the original terminal, ORDER, RRN and INT_REF, no TOKEN required                                                                                                                                                               | vendor correspondence names this endpoint, settlement rules are the same as on `/cgi-bin/cgi_link`, `TRTYPE=90` is refused on this route |
| [`POST /azericard/payer`](payer-page.md) | the payer page's own submission: authorizes, queues the `BACKREF` callback, answers the result page                                                                                                                                                                    | the route, the page and the result page are the simulator's own                                                                          |
| [`POST <BACKREF>`](callback.md) | form-encoded server-to-server callback signed over the published five fields                                                                                                                                                                                            | `azericard.callback-signature` can send it `CORRUPTED` or `ABSENT`, acknowledged by any `2xx`                                            |

| Response                          | Vendor                                                                                                                                                                                                                                                                       | Simulator                                                                             |
|-----------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------|
| `cgi_link` other than `TRTYPE=90` | XML, lowercase elements, `INT_REF` spelled `intref`: `<response><desc><terminal><trtype><order><amount><currency><action><rc><approval><rrn><intref><timestamp><nonce><p_sign></response>` (published example), served as `Content-Type: text/html` (live probe, `TRTYPE=21`) | XML under `text/html` (`AzericardResponse.CONTENT_TYPE`)                              |
| `TRTYPE=90`                       | JSON under `application/json, charset=UTF-8`, keys `terminal`, `actionCode`, `responseCode`, `statusMsg`, `tr_type`, `nonce`, `signature`, `timestamp` (live probe)                                                                                                            | JSON under `application/json; charset=UTF-8` (`AzericardStatusResponse.CONTENT_TYPE`) |
| missing required field            | `HTTP 200`, `text/html`, a human page with no `ACTION`, `RC` or signature (live probe)                                                                                                                                                                                       | the same three sentences in HTML of the simulator's own (`AzericardErrorPage.java`)   |
| an address not served, or a method an address does not answer | nothing published                                                                                                                                                                                                                                | `text/plain` of the simulator's own, never the HTML page: that page is HTTP 200 and names a request field |
| a failure of the gateway nothing answered | nothing published: what the vendor publishes is HTTP `200` carrying either a signed refusal or an unsigned HTML page, and neither answers a fault of the platform behind it | `5xx` with no body and no `Content-Type` (`AzericardWireFaults`) |

Both content types are fixed. No setting serves another format.

- "8.2 Response can be in HTML, XML and JSON format according to Merchant request" concerns status only, names HTML, and
  publishes no mechanism. `Accept: application/xml` on a `TRTYPE=90` probe changed nothing.
- No form-url-encoded gateway response is published or observed. Form encoding is the request and callback encoding.
- There is no `PSIGN` field. The string occurs only in the calculator page's title. The spelling hazards are `<intref>`
  in XML and `signature` in status JSON.
- The missing-field page reads: "Sorry, due to technical fault your request cannot be processed / Error message: Error in
  merchant terminal field / Please try once again or visit us later" (live probe, `TRTYPE=90` without `TERMINAL`). Its
  markup is unpublished and its wording is known for `TERMINAL` only. The simulator's markup and per-field phrasing are
  its own.
- A required field holding a NUL gets the missing-field page naming that field, `TERMINAL` included, and `EMAIL` or
  `BACKREF` holding a NUL gets it only on a payment-creating `TRTYPE` (simulator decision: the gateway publishes no
  answer for an unusable value).
- The missing-field page carries the same four defence headers as the [payer page](payer-page.md#page-and-submission), in
  the same order (simulator decision: the payer's webview posts the signed form to these two routes, so this page is
  read by a browser like any other page these routes answer with).

## Account Settings

`terminalId`, `apiKey` and `apiSecret` are required. `terminalId` is unique in the run. `apiSecret` is a secret field:
no read, screen or bundle carries it (`AzericardTerminal.ACCOUNT_FIELDS`).

| Setting                               | Values                                                                                    | Owner                                                    |
|---------------------------------------|-------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `terminalId`                          | the `TERMINAL`, at most 32 characters                                                     | [Identifier Spaces](fields.md#identifier-spaces)         |
| `apiKey`                              | the merchant's RSA public key (PEM) that request `P_SIGN` is verified against              | [signing](signing.md#authentication-signing-and-transport) |
| `apiSecret`                           | the gateway's RSA private key (PEM) that answers and callbacks are signed with             | [signing](signing.md#authentication-signing-and-transport) |
| `azericard.duplicate-response-code`   | `-1` default                                                                              | [ACTION and RC](results-and-errors.md#action-and-rc)     |
| `azericard.partial-completion`        | `CLOSES_THE_AUTHORIZATION` default, `LEAVES_THE_REMAINDER_CAPTURABLE`                     | [Sales Completion](payments.md#sales-completion)         |
| `azericard.callback-signature`        | `VALID` default, `CORRUPTED`, `ABSENT`                                                    | [callback](callback.md#contract)                         |
| `storedCardSourceTerminalIds`         | comma-separated terminal ids, empty by default                                            | [stored cards](stored-cards.md#rules)                    |
| `azericard.settlement-mac`            | `LIVE_WIRE` default, `PUBLISHED_EXAMPLE`                                                  | [Signature Field Order](signing.md#signature-field-order) |
| `webhook.retryPlan` (run `settings`)  | not declared: setting it is `422`. Callbacks follow `simulator.webhook.retry-delays`      | [provider settings](../../core/configuration.md#provider-settings) |

## Compatibility Checks

`AzericardCompatibilityChecks.all()` ([core rules](../../core/compatibility-checks.md)): a `TRTYPE=1` authorization,
a wrong `P_SIGN`, a request with no `TERMINAL`, a `TRTYPE=90` status refusal, and the audit trail. None checks fixture
or scenario creation, callback retries or idempotency.

## Sources

| Source                                               | URL                                                                                                                                                                                  |
|------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Sandbox integration manual, Azerbaijani              | https://developer-test.azericard.com/                                                                                                                                                |
| Same manual in English (quoted)                      | https://developer-test.azericard.com/en                                                                                                                                              |
| `P_SIGN` calculator                                  | https://developer.azericard.com/i/p-sign                                                                                                                                             |
| Sandbox MAC calculators                              | https://testsite.3dsecure.az/sandbox/p-sign.php, https://testsite.3dsecure.az/sandbox/checkout-reversal-psign.php, https://testsite.3dsecure.az/sandbox/transaction_status_psign.php |
| Merchant integration answers (vendor correspondence) | Azericard's MIT and pre-authorization answers supplied by the integrator                                                                                                             |
| Sandbox gateway probed                               | https://testmpi.3dsecure.az/cgi-bin/cgi_link                                                                                                                                         |

Every source was fetched on 2026-09-10, the sandbox manual again on 2026-09-25. `https://developer.azericard.com/`,
`https://azericard.com/` and the production gateway `https://mpi.3dsecure.az/` answer `403` behind a WAF. Only the
`/i/p-sign` leaf is reachable. The sandbox manual carries the whole contract.

| Probes     | Terminal and key                                            | Shows                                                                                                                                                                                                      |
|------------|-------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-09-10 | an unenrolled terminal                                      | how the gateway refuses a message it cannot authenticate                                                                                                                                                   |
| 2026-09-25 | the published test terminals, signed with the published key | how it refuses a message it *has* authenticated ([live probes](test-data.md#live-probes)), the token-route MAC order ([unpublished orders](signing.md#unpublished-orders))                                 |
| 2026-09-29 | not recorded                                                | the card-save flow walk ([payer page](payer-page.md#published-and-observed), [callback](callback.md#contract)), the token-route MAC order ([unpublished orders](signing.md#unpublished-orders))          |
| 2026-10-12 | the gateway a real merchant reaches                         | the settlement MAC order ([signature field order](signing.md#signature-field-order))                                                                                                                       |

An undated probe in Test Data is from 2026-09-25, any other undated probe is from 2026-09-10. **No 2026-09-10 or
2026-09-25 probe completed a payment**, so they show no successful authorization, settlement or `BACKREF` callback,
with or without the published credentials.

The manual publishes **no `RC` table** and **no MAC order for `/token/cgi_link`**.
