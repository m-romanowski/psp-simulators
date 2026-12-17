# Webhooks and Callbacks

Sending, scheduling and retrying a provider callback, and how a delivery is attempted. Payload shape and signing are in
each provider file. Retry plans are in [provider settings](configuration.md#provider-settings). Delivery rules (delay,
duplicate, drop) are in [scenario rules](scenarios.md#scenario-rules).

## Webhook control

`POST /__simulator/{provider}/webhooks`, `POST .../webhooks/deliver-due`, `GET .../webhooks`.

- `SEND` needs `providerObjectId` and, where the provider names events, `eventType`. `RETRY` needs `webhookJobId`.
- A `SEND` without `delayMs` is attempted before the call answers. With `delayMs` it is scheduled on the run's clock.
- `RETRY` makes one more attempt, also on an exhausted delivery.
- `reuseEventId` replays under the same event id. Byte-identical unless the provider renders each attempt afresh.
- A second `SEND` naming a different outcome for an object that already has one is `422`.
- The caller never names the target: the run's configured targets are the allowlist.
- The response lists every delivery the call scheduled in `deliveries`.
- `attemptOverride` is accepted by the request schema and read by nothing
  (`DeclaredWebhookCall.attemptOverride`).

## Common Webhook and Callback Delivery

- A `2xx` acknowledges, unless the provider needs a separate call (Grow `APPROVE_TRANSACTION`).
- A non-`2xx`, timeout or connection error schedules the next attempt of the retry plan.
- Redirects are not followed. Connect and read timeouts and the response preview size are `simulator.webhook.*`
  properties. The response preview is bounded and redacted.
- Each event keeps a stable event id. A replay reuses it.
- Delays are on the run's clock. `POST .../webhooks/deliver-due`, or the background poll, attempts what is due.

| State           | Meaning                                                                                                                                                                                                                                                                                   |
|-----------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `PENDING`       | not finished. Includes a `2xx` still waiting for a separate acknowledgement: attempts marked `AWAITING_SEPARATE_CALL`, outcome processing                                                                                                                                                 |
| `DELIVERED`     | acknowledged                                                                                                                                                                                                                                                                              |
| `EXHAUSTED`     | out of attempts. Still listed. `RETRY` makes one more                                                                                                                                                                                                                                     |
| `DROPPED`       | withheld by a rule. One trail row, `OUTBOUND_WEBHOOK_DROPPED`, attempt `0`                                                                                                                                                                                                                |
| `UNDELIVERABLE` | cannot be rendered, e.g. the signing account was removed. Trail row `OUTBOUND_WEBHOOK_NOT_SENT`. Reconfigure and retry to send it. With `targetUrl` `null` the provider found no target: the trail row has no path, a `RETRY` is refused `409`, and the provider has to schedule it again |

- A screen retry that names another target, and whose attempt the provider withholds for any reason (Azericard: the
  target is not one of the account's; Stripe: the account is gone), is refused with a refusal row naming the delivery's
  object and a message carrying the provider's reason. The delivery keeps its state, schedule and attempts; a not-sent
  trail row records the withheld attempt. A withheld attempt at the delivery's own target, named or not, makes it
  `UNDELIVERABLE`. The control API retries only the delivery's own target.
- Every attempt is an `OUTBOUND_WEBHOOK_ATTEMPT` trail row with the provider's verdict, the HTTP status, the target and
  the headers sent.
- An attempt's `sentHeaders` is everything it put on the wire, at least the content type. It is `null` on attempts made
  before it was recorded.
- A delivery a rule shaped carries that rule's id as `shapedBy`, and on every trail row it produces.
- Acknowledgement is read at each attempt. A signature is rendered from the account as it stands at each attempt.

## Callback Lab

What `/ui/webhooks` and the rules can do to a delivery:

| Action | How |
|---|---|
| send now, schedule later, retry, replay the same event id, duplicate | control route or screen (`delayMs`, `RETRY`, `reuseEventId`) |
| another configured target for one attempt | screen only |
| drop, delay, duplicate as a rule | scenario rule on `/ui/scenarios` |
| out of order | delay one event with a rule. Grow and Azericard have one callback per object, and Worldline sends none, so none of the three can reorder |
| corrupt signature | account setting: Stripe `webhookSignature`, Azericard `azericard.callback-signature` (`CORRUPTED`, `ABSENT`). No other provider has one |
| remove a required field, change the native status | not supported. Change the object, not the message |

Not supported: a preview of the payload before a manual send (headers and body appear once the delivery exists), and a
route alias as a delivery target.
