# Azericard Payments

Authorization, pre-authorization, completion, reversal and the status inquiry on `POST /cgi-bin/cgi_link`. Completion
and reversal are also served on `/token/cgi_link` ([routes](README.md#routes-and-response-formats)). Field orders for
`P_SIGN` are in [signing.md](signing.md#signature-field-order); outcome codes in
[results-and-errors.md](results-and-errors.md). Index: [README.md](README.md).

## Authorization and Pre-Authorization

`POST /cgi-bin/cgi_link` ("2 E-Commerce integration").

- Request fields: `AMOUNT`, `CURRENCY`, `ORDER`, `DESC`, `MERCH_NAME`, `MERCH_URL`, `TERMINAL`, `EMAIL`, `TRTYPE`,
  `COUNTRY`, `MERCH_GMT`, `BACKREF`, `TIMESTAMP`, `NONCE`, `LANG`, `P_SIGN`, `NAME`, `M_INFO`. None is marked required.
- `TRTYPE=0`: "Pre-Authorization"; "TRTYPE=0 should be sent in the first POST request for preauthorization, and
  TRTYPE=21 should be sent to confirm the order".
- `TRTYPE=1`: "Authorization" in the e-commerce and S2S sections, "Finance document" in the MAC and token sections.
- With the [S2S card fields](fields.md#s2s-card-fields) the answer is immediate XML; without them the request opens the
  [payer page](payer-page.md).
- Response fields: `TERMINAL`, `TRTYPE`, `ORDER`, `AMOUNT`, `CURRENCY`, `ACTION`, `RC`, `APPROVAL`, `RRN`, `INT_REF`,
  `TIMESTAMP`, `NONCE`, `P_SIGN`, plus `<desc>` in every XML example.
- Response `AMOUNT` is "Amount authorized. **Usually, will be equal to original amount plus acquirer's fee**".
  **Simulator decision:** it signs and returns the requested amount; no fee.
- Rejection (live probe): `HTTP 200`, XML, `action=3`, `rc=-17`, `desc=Access denied`, echoing `terminal`, `trtype`,
  `order`, `amount`, `rrn`, `intref`, with `<currency></currency>` empty even when `AZN` was sent, the gateway's own
  `timestamp`, and a signature.

## Sales Completion

`POST /cgi-bin/cgi_link`, `TRTYPE=21` ("2.1.1": "The following data must be posted to confirm the payment").

- Request fields: `AMOUNT`, `CURRENCY`, `ORDER`, `RRN`, `INT_REF`, `TERMINAL`, `TRTYPE=21`, `TIMESTAMP`, `NONCE`,
  `P_SIGN`; the sample also carries `LANG`. `RRN` and `INT_REF` are "from authorization response".
- No response field list is published for `TRTYPE=21/22/24`; the simulator answers with the authorization's fields.
- Vendor correspondence: completion cannot exceed the authorized amount; `/token/cgi_link` serves completion and
  reversal. A hold of 5 followed by `TRTYPE=22` for 3 may be completed with `TRTYPE=21` for 2.
- Simulator decisions: completion only against an approved hold, amount positive, not above the capturable remainder,
  `CURRENCY` equal to the payment's (no relation is published; otherwise `ACTION=3`, `RC=-3`).
- A partial completion closes the authorization unless `azericard.partial-completion` is
  `LEAVES_THE_REMAINDER_CAPTURABLE`, measured against the remainder left after any release. No automatic expiry. The
  correspondence does not establish that partial capture alone releases the remainder.

## Reversal

`POST /cgi-bin/cgi_link`, `TRTYPE=22` ("Online reversal") or `TRTYPE=24` ("Offline reversal"). Request fields and MAC
order are completion's.

- Both sections say "The following data must be posted **for a refund**"; the overview says "to complete and refund the
  payment should send below fields depending on trtype (trtype = 21 – checkout, trtype = 22 – online reversal, trtype =
  24 – offline reversal)", and the gateway "requests a reversal of **the pending or completed** transaction".
- Vendor correspondence: `TRTYPE=22` releases part of an uncaptured hold before completion of the remaining amount. A
  partial release keeps the original references and reduces the capturable balance.
- Unpublished: online versus offline semantics, partial reversal of completed money, partial hold release with `24`,
  repeat handling and idempotency, and how completion and reversal are ordered against each other.

What the simulator does:

- `22` and `24` can release the whole uncaptured hold or reverse all reversible completed money.
- Only `22` accepts a partial uncaptured-hold release, recorded as `RELEASE` with no capture or refund, and only while
  nothing was completed on the payment. A completion may follow that partial release but cannot exceed the remainder.
- After a full hold release or a reversal of completed money, completion is refused (`RC=-3`).
- Once anything was completed, `22` reverses the completed money only, in full. A remainder left capturable cannot be
  released partly (`RC=-3`), because the correspondence covers a release before completion only.
- A repeated identical partial `22` is applied again and appends another `RELEASE`, because no replay rule is
  published.
- A hold that completed nothing reports `refundsAccepted` `true` with `refundableRemainder` zero; the release is
  reported by `capturableRemainder` ([state response rules](../../core/README.md#state-response-rules)).

## Transaction Status

`POST /cgi-bin/cgi_link`, `TRTYPE=90` ("8.1"). Refused on `/token/cgi_link`.

- Request fields: `TRAN_TRTYPE` (1-2), `ORDER` (6-20), `TERMINAL` (8), `TRTYPE=90`, `TIMESTAMP` (14), `NONCE` (1-64),
  `P_SIGN` (1-256).
- Window: "Merchant can send transaction status request to E-commerce gateway **during 24h from transaction request
  time**."
- Response, published only as labels ("8.2"): `ACTION`, "Response code", "Transaction Status message", `TERMINAL`,
  "Card number", "Transaction amount", "Transaction currency", "Transaction date", "Transaction state", "Merchant order
  id", "Banks approval code", "Transaction RRN", `INT_REF`, "Original transaction TRTYPE", "Timestamp", "Nonce",
  `P_SIGN`. **No concrete status response is published.**

Observed refusal (live probe):

```json
{
  "terminal": "77777777",
  "actionCode": "3",
  "responseCode": "-17",
  "statusMsg": "Access denied",
  "tr_type": "1",
  "nonce": "2c9434b2aa5bb4af",
  "signature": "5EC7B408...",
  "timestamp": "20260910115344"
}
```

This settles key spelling, content type and signing; `tr_type` carries the request's `TRAN_TRTYPE`. It settles nothing
about a success. **Simulator decision:** a success adds `amount`, `currency`, `transactionDate`, `order`, `approval`,
`rrn` and `intRef`, key names of its own.

| Inquiry                                                   | Answer                                                                                                                                                |
|-----------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------|
| signed, `ORDER` unknown                                   | `responseCode` `-24`, `statusMsg` "Transaction context mismatch" (live probe); `actionCode` `3` is a simulator decision (not recorded by the probe) |
| `ORDER` known, only transactions older than 24 hours      | `-5` (simulator decision)                                                                                                                             |
| `ORDER` names more than one transaction inside the window | `-6` (simulator decision)                                                                                                                             |
