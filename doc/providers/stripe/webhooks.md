# Stripe Webhooks

## Transport and Signing

| Transport/signing | Contract | Evidence |
|---|---|---|
| Request | POST JSON to merchant URL; `Content-Type: application/json` | rule (JSON POST) [webhooks]; inference (content type) |
| Acknowledgement | Quick `2xx`; redirects fail | rule [webhooks] |
| Signature | `Stripe-Signature` when [`webhookSecret`](README.md#account-settings) is configured; timestamp `t=`, scheme `v1=` | rule [webhooks] |
| MAC | HMAC-SHA256 of `timestamp + "." + actual JSON body`; ignore non-v1 schemes | rule [webhooks] |
| Published schemes/sample | Live v1; test may add fake v0; `t=1492774577,v1=5257a869...,v0=6ffbb59b...` on one line | rule/example [webhooks] |
| Secret rotation | Multiple v1 signatures; previous secret retained up to 24 hours in Stripe; simulator signs with configured secret | rule [webhooks]; decision |
| Receiver tolerance | SDK default five minutes; configurable; Stripe says not to use zero. Simulator enforces none and can send stale timestamp/corrupted signature | rule [webhooks]; decision |
| Attempts | Fresh timestamp/signature each attempt; identical timestamps can produce identical signatures | rule [webhooks] |
| Body/withholding | [Stored signed bytes and history](request-handling.md#withholding-and-write-effects) | decision |
| Missing account | Do not send unsigned; own-target attempt becomes `UNDELIVERABLE`; screen retry to another target refuses without effects | decision |
| Retries | Stripe live: up to three days exponential backoff; sandbox: three retries across a few hours. Simulator: [`simulator.webhook.retry-delays`, no per-run plan](README.md#account-settings) | rule [webhooks]; decision |
| Ordering | No guaranteed event order; `created` is seconds, distinct events can share it | rule [webhooks] |
| Deduplication | Same Event may repeat: use event id; distinct Event objects for one notification: use `data.object` id + event type, not `created` | rule [webhooks] |
| Controls | Duplicate event id, delayed delivery, corrupt signature and stale timestamp ([`webhookSignature`, `webhookTimestampAge`](README.md#account-settings)), convergence with GET unless scenario overrides | decision |

## Event Envelope

| Event envelope | Simulator value | Evidence |
|---|---|---|
| `id`, `object`, `type` | Event id, `event`, type below | rule [event-object] |
| `api_version` | [Scheduling-time account default](api-versions.md#answered-versions) | rule/decision there |
| `created` | Event timestamp in seconds | rule [event-object] |
| `livemode`, `pending_webhooks` | `false`, `0` | decision |
| `request` | `{"id": null, "idempotency_key": null}` | rule/example [event-object]; decision |
| `data.object` | API's PI or Refund shape, subject to [withholding](request-handling.md#withholding-and-write-effects) and [version changes](api-versions.md#version-changes) | rule [event-object]; decision |
| `account`, `context` | Published nullable attributes, omitted here; published `api_version`/`request` also nullable | rule [event-object]; decision (omission) |
| Scheduling | Control API, or pending outcome; only PI and Refund subjects; PI event must match attained state | decision |

## Event Types

| Event | Stripe meaning | Simulator | Evidence |
|---|---|---|---|
| `payment_intent.amount_capturable_updated` | Funds capturable; Stripe sends on every capture regardless of amount/final flag | Only while `requires_capture`; closing capture reports succeeded alone | rule [event-types], [multicapture](https://docs.stripe.com/payments/multicapture); decision (state check) |
| `payment_intent.succeeded` | Payment completed | yes | rule [event-types] |
| `payment_intent.payment_failed` | Failed attempt to create payment method/payment | yes | rule [event-types] |
| `payment_intent.canceled` | Intent cancelled | yes | rule [event-types] |
| `refund.created` | Refund created | yes | rule [event-types] |
| Unsupported event names/subjects | [Omissions](README.md#what-still-cannot-be-trusted-here) | Refuse by name | decision |

[event-object]: https://docs.stripe.com/api/events/object
[event-types]: https://docs.stripe.com/api/events/types
[webhooks]: https://docs.stripe.com/webhooks
