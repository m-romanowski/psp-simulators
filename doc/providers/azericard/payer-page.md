# Payer Page

The hosted card page a `TRTYPE=0/1` request or a card save without card fields opens. The route `POST /azericard/payer`,
the page and the result page are the simulator's own. Index: [README.md](README.md).

## Published and Observed

| Statement                                                                                                                                                                                                                                                                                                                                                      | Evidence                             |
|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------|
| the interface uses "the standard CGI/WWW forms posting method"                                                                                                                                                                                                                                                                                                 | published rule ("1 Overview")        |
| MAC is needed "for at least the transactions passed through cardholder browser redirects"; completion and reversal are "sent directly to e-Commerce Gateway"                                                                                                                                                                                                  | published rule ("P-Sign generation") |
| diagram "1.1": order generation, request for payment page, payment page generation, payment page redirection, "Customer fills payment detail", payment authorization, and a separate "Call back service" to the merchant                                                                                                                                      | published rule                       |
| "TRTYPE=0 should be sent in the first POST request for preauthorization, and TRTYPE=21 should be sent to confirm the order after successful return information"                                                                                                                                                                                              | published rule ("2")                 |
| the sandbox form `https://testsite.3dsecure.az/sandbox/auth.php` posts `TERMINAL`, `AMOUNT`, `CURRENCY`, `ORDER`, `DESC`, `MERCH_NAME`, `MERCH_URL`, `EMAIL`, `TRTYPE`, `COUNTRY`, `MERCH_GMT`, `TIMESTAMP`, `NONCE`, `BACKREF`, `NAME`, `M_INFO`, `NOTIFY_URL` and no card field                                                                            | published example                    |
| the §2.3 S2S request is the only one carrying card fields, and every published synchronous authorization answer is §2.3's                                                                                                                                                                                                                                     | published rule and example           |
| a `TRTYPE=0/1` or card-save request without card fields travels through the payer's browser to a hosted card page                                                                                                                                                                                                                                             | inference from the five rows above   |
| card save: the merchant's server hands the signed fields and the static `/token/cgi_link` URL to its app; the app's webview posts them to the gateway; a card form (number, expiry, CVC, cancel) opens; after it a page says the payment succeeded or failed and offers a button back to the merchant; the result reaches the merchant's server as a callback carrying `TOKEN`; the saved card is later charged server-to-server with `MERCH_TRAN_STATE=M` | live probe, 2026-09-29               |
| the hosted page's fields and markup, where the browser goes afterwards, and whether `BACKREF` is posted by the gateway or by the browser                                                                                                                                                                                                                       | unpublished                          |
| section 11's page ("redirected by clicking "back" button or after 60 seconds") belongs to the money-transfer product on `testmt.azericard.com`                                                                                                                                                                                                                 | published rule; not applied here     |

## Which Requests Open the Page

| Behaviour                                                                                                                                                                                                                                                                                   | Reason                                                                   |
|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| a `TRTYPE=0/1` request without `CARD` on `/cgi-bin/cgi_link`, and a card save without `CARD` on `/token/cgi_link`, are answered `200 text/html; charset=utf-8` with the card page; a request carrying `CARD` is answered at once with XML                                                     | the §2.3 card fields separate the S2S variant from the browser variant   |
| a stored-card or MIT payment (`TOKEN`) is always answered at once                                                                                                                                                                                                                           | it names its card                                                        |
| every refusal comes first: missing field page, `P_SIGN` and `TIMESTAMP` (`-17`), a terminal no account holds, a callback with no configured target (the missing-field page naming `BACKREF`), an `ORDER` trace already claimed that day or held by an open page of the same terminal (`ACTION=1`) | simulator decision: a misconfiguration is reported before the payer types a card |
| an open page holds its `ORDER` trace until it reaches an outcome, in the same database row a payment claims it with; a §2.3 authorization for that trace is answered `ACTION=1`; the session and its trace hold are written in one transaction                                               | the trace is unique "within a day for the terminal id" (published rule)  |
| the same signed form posted again while its page is open is served that page again; any other request for the same trace is answered `ACTION=1`                                                                                                                                            | simulator decision: the page is `no-store`, so a webview retry, a double tap or a reload re-posts the form |
| an open page has no expiry                                                                                                                                                                                                                                                                  | none is published; the only published bounds are the 1-hour `TIMESTAMP` skew, the 24-hour status window and the 1-year subscription; every other expiry is a knob |

## Page and Submission

| Behaviour                                                                                                                                                                                                                                                                        | Reason                                                                                   |
|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------|
| the page shows `MERCH_NAME`, `DESC`, `AMOUNT` with `CURRENCY` and `ORDER`, and asks for the card number, the expiry as `MM/YY` and the CVC, with **Pay** and **Cancel payment**; it posts to `POST /azericard/payer` with a hidden 32-character hex session id                   | simulator decision; the webview is assumed to post the form, as "forms posting" describes |
| the session is held server-side with the signed request minus any card field and `M_INFO`, and names its test run; the submission needs no test-run header                                                                                                                      | simulator decision: nothing the page authorizes, signs or calls back with reads `M_INFO` |
| the submission authorizes through the same code, state, ledger and audit as the S2S request, under the [card rule](test-data.md#test-cards); **Cancel payment** is declined `ACTION=2`, `RC=ZZ` and records the payer outcome `ABANDONED`                                         | simulator decision                                                                       |
| the [`BACKREF` callback](callback.md) is queued, with `TOKEN` for a card save, `EXT_NET_REF` for an MIT card save and the masked `CARD`; if its target was removed after the page opened, the page answers `422`, changes nothing and stays open                                   | live probe for the server-side callback; the refusal is a simulator decision            |
| the authorization, the page's outcome and the queued callback are written in one transaction; a failure in any of them leaves no payment and the page open and payable                                                                                                         | simulator decision                                                                       |
| the result page reads **Payment successful** or **Payment failed** with the amount, currency, order, `RRN` and merchant name, and a **Return to the merchant** link to `MERCH_URL` (`http` or `https` only)                                                                     | live probe for the page; `MERCH_URL` behind the link is a simulator decision            |
| every page answer carries `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer` and `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'`                | simulator decision: the page takes a card, and nothing publishes it as embeddable       |
| a scenario rule answering in place of the authorization is delivered to the browser, or refuses a control-API completion with `422`; the page stays open, and the rule's story advances as it would for any request                                                           | simulator decision: a fault-then-success story reaches its success on the next submission |

## Concurrency and Reset

All simulator decisions.

- Submitting a page again shows the outcome it reached and authorizes nothing. A submission arriving while another is
  being authorized is answered `409` and authorizes nothing. A submission for a page reset away meanwhile is answered
  `404`.
- A submission holds its page with a database row lock, which the database releases when that transaction commits,
  rolls back or loses its connection; no timeout decides that a holder is dead.
- A reset deletes a page and, by the foreign key's `on delete cascade`, its trace hold in one statement, so a page
  handed off while a reset runs is either cleared with its hold or survives it with its hold. A submission being settled
  when a reset starts finishes first, and the reset then clears what it wrote. The page row is locked before its trace
  row, the order a submission takes them in.

## Audit and Control

All simulator decisions.

- A submission is recorded as an inbound and an outbound row at `/azericard/payer`, with the card fields redacted, under
  the session's run with `OBJECT_CORRELATION`.
- A submission naming a session no run holds is recorded the same way, `404` naming no session, under the run its
  `testRunId` query parameter names, or `UNKNOWN`, with no rule.
- The open page is an object in `NOT_INITIALIZED`. The control API and the screens finish it by naming a published card
  as `azericard-2601`, `azericard-0780` or `azericard-0724`.
