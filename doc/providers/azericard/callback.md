# Merchant Callback

Queued by the [payer page](payer-page.md) and by [`/token/cgi_link`](stored-cards.md#rules). A §2.3 request on
`/cgi-bin/cgi_link` queues none, as nothing there says so. Index: [README.md](README.md).

## Contract

- The fields are published as quoted `"FIELD"="value"` pairs (published example). `POST`,
  `application/x-www-form-urlencoded` and server-to-server delivery are unpublished: simulator decision, matching a live
  probe (2026-09-29) in which the result reached the merchant's server.
- Signed by the gateway over `AMOUNT`, `TERMINAL`, `APPROVAL`, `RRN`, `INT_REF`, verified with the Azericard/MPI public
  key after `hex2bin` (published rule, stated three times). Empty fields contribute `-` with no length
  ([signing](signing.md#authentication-signing-and-transport)).
- Unpublished: acknowledgement rule, retry schedule, attempt cap, handling of non-2xx or timeout. **Simulator
  decision:** any `2xx` acknowledges. Anything else, or no answer, is a refusal (`AzericardCallbackAcknowledgement.java`).
  Retries follow the simulator's default plan ([Account Settings](README.md#account-settings)).
- One payment sends one callback, so the preset `webhook-out-of-order` has nothing to reorder (`AzericardPresets`).
- `CARD` is sent as twelve `*` and the card's last four digits when the payment's card was entered on the payer page or
  sent in the §2.3 fields (simulator decision: the published sample shows only `"CARD"="xxxxxxxx"`).
- `azericard.callback-signature`: `VALID`, `CORRUPTED` or `ABSENT` (the last two are the simulator's own).
- Every field of a callback is read off the stored payment (`AzericardCallback.of`).

## Delivery Target

Stored-card requests carry no callback URL of their own. The target is `BACKREF` or simulator configuration
(inference). These rules apply to a callback queued by an immediate `/token/cgi_link` answer. The payer page refuses a
missing target before the card form ([payer page](payer-page.md#which-requests-open-the-page)).

- With no target, the authorization is answered as usual and the callback delivery is `UNDELIVERABLE` with its reason.
- A `BACKREF` that is not a target of the terminal's account is kept as the delivery's target, withheld at each attempt
  with a not-sent row on the audit trail, and reached by retrying once it is configured, or by a retry naming a target
  configured for that account.
- With no `BACKREF` and not exactly one target for the account, the delivery has no target at all and a not-sent row
  with no path is on the audit trail. Attempting it is refused (`409` on the control API, a refusal on the screen), and
  `POST /__simulator/azericard/webhooks` re-sends the payment's callback once a single target is configured.
- A retry naming a target that is not configured for the terminal's account is refused: nothing is posted, the delivery
  keeps its state, schedule and attempts, and a not-sent row records the withheld attempt.

## Card-Storage Callback

Published example ("6.1", "6.2", "7.1", "7.3"):

```
"AMOUNT"="xx", "CURRENCY"="AZN", "ORDER"="xxxxxxxxxxxx", "ACTION"="xxxxx", "RC"="xxx",
"APPROVAL"="xxx", "RRN"="xxx", "INT_REF"="xxxxxxxx", "EMAIL"="xxxxxxxx", "CARD"="xxxxxxxx",
"TOKEN"="xxxxxxxx", "TERMINAL"="xxxxxxxxx", "TRTYPE"="x", "TIMESTAMP"="xxxxxxxxxxxxxx",
"NONCE"="xxxxxxxxxxxxxxx", "P_SIGN"="xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"
```

with `"EXT_NET_REF"="xxxxxxxxxxxxxxxxxxxxx"` appended on the recurring card-save flows. The placeholder widths of
`ACTION` (5) and `RC` (3) contradict the tables (`1`, `02`). The tables govern.
