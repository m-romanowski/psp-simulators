# Webhooks and Callback Delivery

How the kernel delivers a provider's webhook or callback, and what stays with the provider. The common model is in
`doc/core/README.md`, "Common Webhook and Callback Delivery". Shaping a delivery with a scenario is in
[scenarios-and-faults.md](scenarios-and-faults.md#request-rules-and-delivery-rules); withholding its body is in
[withholding-and-redaction.md](withholding-and-redaction.md#delivery-declarations).

## Payload encoding belongs to the provider

Webhook payloads are not uniformly JSON. Encoding, nesting and parameter repetition belong to the provider.

- Grow and Azericard callbacks are form-encoded. Grow nests keys (`data[customFields][cField1]`).
- Azericard needs a negative test with duplicate parameters, so the writer must be able to repeat a key
  (`doc/providers/grow/README.md`, "Merchant Callback Contract", `doc/providers/azericard/README.md`, "Merchant
  Callback", "Error and Fault Scenarios").
- Stripe and Autra send JSON.

## Each attempt may be rendered afresh

Delivery storage may keep a rendered payload, but the provider must be free to render each attempt.

- Stripe's `Stripe-Signature` signs `t.payload`, where `t` is the time of the attempt, and a stale timestamp must be
  reachable only by configuration (`doc/providers/stripe/README.md`, "Webhooks"). The time between attempts has no
  upper limit in simulator time.
- `AttemptRendering.renderFor(delivery, instant)` answers either nothing, which sends the stored payload, or a fresh
  render. A replay is an attempt and is rendered again.

| Provider  | Registers                                                                                                     |
|-----------|---------------------------------------------------------------------------------------------------------------|
| Grow      | nothing (unsigned)                                                                                            |
| Azericard | nothing (its signature covers only payment fields)                                                            |
| Stripe    | `StripeWebhookRendering`, which re-signs each attempt and reaches a stale timestamp only through `webhookTimestampAge` |
| Worldline | sends no callbacks                                                                                            |

## Acknowledgement belongs to the provider

Webhook delivery is not "2xx means delivered". Acknowledgement may need a separate inbound call. Grow can hold a
delivery until `approveTransaction`, keeps a missing acknowledgement visible and retryable, and resends up to 5 more
times (`doc/providers/grow/README.md`, "Approve Transaction Callback"). The common model allows this
(`doc/core/README.md`, "Common Webhook and Callback Delivery").

## Delivery is claimed by conditional updates

No transaction is held across an outbound call. The delivery protocol is a sequence of conditional updates:

- A single conditional `UPDATE` claims a delivery, and writes a refused attempt's outcome, not a marker. A second
  drainer skips the delivery. A crash leaves it retried or visibly exhausted.
- The settle is conditional on the attempt count, so a slower attempt cannot overwrite a higher count.
- The settle is conditional on the delivery state, so a late attempt cannot overwrite `DELIVERED` with `PENDING`.
- A manual retry re-arms the delivery in the same statement that claims it.
- Deleting a delivery cascades to its attempts through the foreign key. Attempts are never deleted separately.
- Due-ness depends on each run's clock, so the poll scans every unfinished delivery. It reads only the columns it needs,
  never the bodies, and reads each run's clock once per drain. A pinned clock holds deliveries pending indefinitely.

## Outbound transport

Outbound delivery is one `post` that returns a status and a bounded preview. Every provider built needs only that, and no
contract here reads the merchant's body to decide anything.

- Endpoint verification by GET-and-echo is Worldline Connect's, not Direct's; Direct publishes dedicated test endpoints
  instead (`doc/providers/worldline/README.md`, "Webhooks"). A provider that needs such a call adds a second port
  operation that compares the whole body. The preview cannot do this, because it is bounded.
- Destroy the outbound `HttpClient` explicitly. Its threads outlive a closed application context.
- A request the client rejects before sending anything (a bad target, or a header the transport reserves) is reported
  the same way as a failed connection.
- The simulator's configuration validator checks the read timeout, because `HttpRequest.timeout` accepts zero.
  `connectTimeout` rejects zero on its own.
- `HttpRequest.timeout` does not limit the streaming of the body. A chunked body that never ends has to be bounded some
  other way.
- The stored merchant response preview is bounded in bytes, not characters, so a cut can split a character into
  U+FFFD. The body arrives as a list of buffers, and each buffer gets only the room the earlier ones left.
