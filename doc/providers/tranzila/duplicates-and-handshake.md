# Tranzila Duplicate Protection and Handshake V2

The two mechanisms DirectNG's "Preventing Duplicate Transactions" names: `DCdisable`, read on create, the payment page,
Hosted Fields and 3-D Secure completion; and the Handshake V2 `thtk`, which locks a page or Hosted Fields charge to its
terminal and amount.

## Duplicates and DCdisable

No idempotency key or header is published. Duplicate protection is `DCdisable` (published rule, "Prevent Duplicate
Transactions"; DirectNG "DCdisable"):

| Rule                                                                                       | Evidence           | Simulator                                                          |
|--------------------------------------------------------------------------------------------|--------------------|--------------------------------------------------------------------|
| API: `user_defined_fields: [{"name":"DCdisable","value":"…"}]`; page: parameter `DCdisable` | published rule     | both read                                                          |
| "The duplicate check is performed up to 24 hours back", "at the parent terminal level"     | published rule     | 24 hours on the run clock, per terminal, `txn_type` and `verify_mode` |
| "If the original transaction failed, `DCdisable` will not prevent a retry"                  | published rule     | only an approved original of the same `txn_type` (for `verify`, the same `verify_mode`) blocks; a request arriving while another under the same key runs waits for it, then is answered as its duplicate if it was approved or proceeds if it was declined |
| maximum 254 characters; `22103` "Invalid DCdisable"                                        | published rule, schema | over 254 → `22103`                                             |
| duplicate messages "This payment has already been made, please contact the business" / "This payment has already been paid. Please contact customer service." | published rule | API: `200`, `error_code` `0`, the first message, and the original's `transaction_result`; no second transaction |
| DCdisable is not a universal idempotency key for JSON calls                               | vendor correspondence | applied on create (to every `txn_type`), on the payment page, on the Hosted Fields and on 3-D Secure completion; no other route |

The duplicate answer is a simulator decision: no shape is published, and Tranzila's only published duplicate answer
(Dtran, legacy CGI) is "the original response" plus a flag, so a client that retried after a timeout gets the
transaction it already made.

The idempotency inspector records the `DCdisable` value exactly as the client sent it, under a key name carrying its
scope (`DCdisable debit`, `DCdisable verify 5`, `DCdisable reversal`, …), so a 254-character value is kept whole. Each
request is kept with the answer its client received, withheld as the trail withholds it: the API's JSON; the page's
return fields, or for a duplicate the text the page shows; the Hosted Fields' answer with its `transaction_response`.
A 3-D Secure completion that meets an approved original under its `DCdisable` is kept under that key as a refused
duplicate, as a create is.

### NUL Characters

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

## Handshake V2

`POST /v2/handshake/create`, four auth headers ([Authentication and Transport](README.md#authentication-and-transport)),
`{terminal_name, sum, request_params}`; `terminal_name` and `sum` required (published schema).

| Answer | Body (published example)                                                             |
|--------|--------------------------------------------------------------------------------------|
| `200`  | `{"error_code":0,"message":"Success","thtk":"w5129f9cdd2ab53675bbb675c6b59dc51df3b8ce5f"}` |
| `400`  | `{"error_code":400,"message":""}`                                                    |
| `401`  | `{"error_code":401,"message":"Unauthorized"}`                                        |

- `thtk`: `w` and 41 lowercase hex digits, the length of the published example (simulator decision).
- `400`: a body outside the schema (`terminal_name` a string, `sum` a JSON number above zero, `request_params` an
  object, no other field), and a `sum` of more than 15 digits, more than 6 decimals or written with an exponent
  (simulator decision: no bound is published, and the bound keeps an absurd number from being expanded).
- `401`: a `terminal_name` other than the app key's terminal, a missing or wrong authentication header, or an app key no
  account holds (simulator decision: the published bodies carry no reason).
- "Handshake data is retained for **20 minutes** to allow for direct retries. A successful charge resets the timer."
  (published rule). Enforced on the run clock: an approved attempt on the page renews it for 20 minutes; a declined
  one does not.
- An amount that does not match: `"Illegal Operation 912791"`, "no transaction is executed" (published rule: checked
  "After form submission"). The page also checks the `thtk` when it is opened (simulator decision: the page's `sum`
  cannot change between opening and paying, so the mismatch is known at once): it must name a live handshake of the
  page's terminal locking the page's `sum`, compared as numbers. When the payer pays, the handshake must still be
  live. Either refusal executes nothing.
- A page call sent with a `thtk` is resolved to the test run that holds that handshake when its terminal name is
  configured in more than one run.
- `request_params` is "returned upon transaction completion" (published rule): each top-level member is echoed in the
  browser return and notify as a field of its own, a string as itself, a number as written and anything else as JSON
  text, after the page's own fields and never in place of one (simulator decision: the published text does not say how
  an object comes back in a form).
- Hosted Fields requires a `thtk` ("All use and interaction with Hosted Fields requires the use of a secure
  'handshake'"). The payment page requires one only once "Enable Hand Shake" is set in the dashboard; simulator
  decision: the page checks a `thtk` when sent and serves without one, as a terminal without that setting does.
