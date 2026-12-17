# Grow Hosted Payment Process

`createPaymentProcess` and the payer page behind its `url`. `chargeType=3` saves a card (token only), `chargeType=2`
places a hold (J4/J5) that [holds.md](holds.md) settles or voids. Evidence classes:
[README](README.md#evidence-classes).

## Create Hosted Payment Process

`POST /api/light/server/1.0/createPaymentProcess`, from create-payment-process-6 (token only) and
create-payment-process-10 (hold).

| Field                                     | Rule                                                                                                                           |
|-------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------|
| `pageCode`, `userId`                      | required                                                                                                                       |
| `chargeType`                              | required: `3` "Create Token", `2` "Suspended Charge". The simulator refuses any other value with `54` naming `chargeType`      |
| `sum`                                     | required. Must be "1" on the token-only flow                                                                                   |
| `saveCardToken=1`                         | required on token only, optional on the hold. A token-only request without it is answered `54`                                |
| `description`                             | required                                                                                                                       |
| `successUrl`, `cancelUrl`                 | required. `successUrl` must be HTTPS and not localhost                                                                         |
| `notifyUrl`                               | optional to Grow, and every callback scenario here needs it. "Server updates cannot be sent to a localhost address." (server-response-1). Postman: "must be an external URL (NOT localhost!)" |
| `pageField[fullName]`, `pageField[phone]` | required. `fullName` must hold at least two names                                                                              |
| `pageField[email]`                        | optional                                                                                                                       |
| `cField1`..`cField9`                      | optional. This contract sends `cField1` as the merchant session token, and `cField2` as the payment intent id on the hold only |
| `companyCommission`                       | optional platform field: "must be sent in ILS", "excluding VAT", fixed amount, "applied per transaction". Postman sends it empty. The simulator accepts it and ignores it |
| `productData[0][...]`                     | optional. The J4/J5 page spells `catalogNumber`/`itemDescription`, and the token-only page spells `catalog_number`/`item_description`. Which one the endpoint accepts is undetermined |
| `paymentNum`                              | optional, `1-12`                                                                                                               |
| `maxPaymentNum`                           | optional. J4/J5 page: "The payments number must be minimum 2". Token page: the payer "can choose between 1- the value"         |

- Both `paymentNum` and `maxPaymentNum` in one call: `736`. The simulator enforces this. An account for regular
  payments that sends either one: `740`, which the simulator does not model.
- No hold-lifetime parameter exists ([Capture Window and Automatic Void](holds.md#capture-window-and-automatic-void)).
- The token-only callback reports `statusCode` `11` with `sum` `1`, the same as a hold. Grow does not say whether that
  1-unit transaction can be settled or whether it expires. The simulator maps it to `SUCCEEDED` (card registered) and
  never expires it.
- A NUL in `description`, `successUrl`, `cancelUrl`, `notifyUrl`, `pageField[fullName]`, `pageField[phone]` or
  `pageField[email]` is answered `54` naming that field, as if missing: Grow publishes no code for an unusable value
  (decision).
- A `userId` or `pageCode` holding a NUL names no business, so it is answered as an unknown credential on every route
  (decision).
- Order of checks in the simulator: amount (`707`), required fields (`54`), a field holding a NUL (`54`),
  `saveCardToken` on token-only (`54`), credentials (`701`), `chargeType` value (`54`), instalment pair (`736`).

Success (example, delayed-payment-response):

```json
{
  "status": 1,
  "err": "",
  "data": {
    "processId": "734754",
    "processToken": "2153287cd9af46457ae842337250b78d",
    "url": "https://sandbox.meshulam.co.il/far?l=89a71a421b8e0686024fbb762dab61e1"
  }
}
```

Failures: `54`, `707` and `701`, with the texts in [Invalid Credentials](transport-and-credentials.md#invalid-credentials).
The `701` callback failure example on token-server-response carries the same short text the wire uses.

## The Hosted Page, and What Completing It Produces

`GET /far?l=<link>` and `POST /far`

**This whole section is a simulator decision.** Grow publishes the URL and nothing behind it. What Grow does publish is
what the completion must produce: the callbacks in [Merchant Callback Contract](callbacks.md#merchant-callback-contract),
the zeroed row in [Get Payment Process Info](lookups.md#get-payment-process-info), and the three test cards.

| Outcome   | Process `statusCode`   | Normalized                                                    | Callback                              | Redirect    |
|-----------|------------------------|---------------------------------------------------------------|---------------------------------------|-------------|
| paid      | `11` `עסקה מושהית`     | `chargeType=2`: `READY_FOR_CAPTURE`. `chargeType=3`: `SUCCEEDED` with a `cardToken` | success form           | `successUrl` |
| declined  | `0` `לא שולם`          | `FAILED`                                                      | envelope failure (`701`), no status pair | `cancelUrl` (decision) |
| abandoned | `0` `לא שולם`          | `NOT_INITIALIZED`                                             | none                                  | `cancelUrl` |

- What decides the shape is `chargeType` and not `cField2`. The `cField2` rule in
  [Flow Discrimination](callbacks.md#flow-discrimination) is what a merchant reads off an inbound callback.
- The redirect carries only the `cField` values (rule, the-process). Where a decline redirects is unpublished.
- A paid or declined completion resolves the callback target before it writes the outcome. If the run addresses no
  target for it, the page answers `422`, sends nothing and leaves the process open. That happens when `notifyUrl` is not
  among the run's callback targets, or when there is no `notifyUrl` and the merchant has no single target.
  `createPaymentProcess` itself accepts any `notifyUrl`.

Link and recording:

- The `l=` value is drawn once, stored beside the process and unique across test runs. It is not derived from
  `processId`.
- A `POST` is recorded as an inbound and an outbound row at `/far`, with `l` redacted, under the process's run with
  `OBJECT_CORRELATION`. A `POST` for a link no process holds is recorded the same way, `404` naming no process, under the
  run its `testRunId` query parameter names, or `UNKNOWN`, with no rule. A `GET` is not recorded.

Page and headers:

- The page and its refusals are HTML5 documents with a `width=device-width` viewport, laid out for a phone's webview.
- Every answer carrying a document (the page, its refusals and the page for a link this simulator does not hold)
  carries `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer` and
  `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'`, in that order: the page is one
  self-contained document with inline style, no script and no external resource.
- The policy names no `form-action`, because the form is posted to this origin and answered with a redirect to
  `successUrl` or `cancelUrl` off it, and browsers disagree on whether `form-action` is checked again across that hop.
- The `303` a completion is answered with carries none of those four headers. A redirect has no document, so it would
  declare a policy governing nothing, and it is the answer of this route a shop's own client reads.

Cards:

- The payer picks a card by alias, never by number: `sandbox-4580`, `sandbox-0000` and `sandbox-1121` stand for
  `4580458045804580`, `4580000000000000` and `4580111111111121`. A payment-method fixture seeded into the run is offered
  under its own alias.
- The three sandbox cards differ only in `cardSuffix`. The other descriptors come from Grow's own record example:
  `Foreign`/`2`, `Visa`/`3`, `0424`.
- The chosen card appears in the callback, the process, the transaction record and every later lookup, settle, refund
  and token charge. A completion made through the control callback route describes the first sandbox card. A seeded card
  whose brand or funding is in neither published code table carries `""` for that code.
