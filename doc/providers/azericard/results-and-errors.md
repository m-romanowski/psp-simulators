# Azericard Results and Errors

The `ACTION`+`RC` pair, how it normalizes, and the faults served. Index: [README.md](README.md).

## ACTION and RC

A result is the **pair** `ACTION` plus `RC`, both always present (published rule and example,
`<action>0</action><rc>00</rc>`).

| `ACTION` | Published meaning (e-commerce table)                       | Simulator emits it for                                                                              |
|----------|------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|
| `0`      | Transaction successfully completed                         | success, with `RC=00`, `desc=Approved`                                                              |
| `1`      | Duplicate transaction detected                             | an order-trace collision, `RC` = `azericard.duplicate-response-code`                                |
| `2`      | Transaction declined                                       | a scenario decline, `RC` from the scenario; a card not accepted or a cancelled payer page, `RC=ZZ` |
| `3`      | Transaction processing error ("Tranzaksiya emal xətası")   | message refusals (`-17`, `-24`) and the invented codes below                                        |
| `6`      | Repeat of a declined transaction                           | never                                                                                               |
| `7`      | Repeat of a transaction with an authentication error       | never                                                                                               |
| `8`      | Repeat of a transaction that terminated without a response | never                                                                                               |

- The S2S, GooglePay and ApplePay tables publish only `0`–`3` and gloss `3` as "Transaction processing fault".
- `ACTION=3` is an **error**, not a pending outcome, and terminal; correlation fields may be empty. The only published
  example: `<desc>Authentication failed</desc> ... <action>3</action> <rc>-19</rc> <approval></approval> <rrn></rrn>
  <intref></intref>`.
- `ACTION=6`, `7`, `8` are defined by what is repeated, not by the repeat's outcome.
- `ACTION=1` is tied to no published rule; the simulator answers it for a trace collision.
- `desc` is published only for `Approved`, `Access denied` and `Authentication failed`; the simulator sends an empty
  `desc` elsewhere.
- `RC` is "Transaction response code (ISO-8583 Field 39)", size `02`. With `ACTION=2` it is the issuer's code; with
  `ACTION=3` the gateway's own, and every known one is negative. The simulator emits `RC` as an opaque string.
- A configured `azericard.duplicate-response-code` is admitted against `-?[0-9A-Za-z]{1,2}`
  (`AzericardDuplicateCode.SHAPE`), default `-1` (`AzericardDuplicateCode.DEFAULT`). Only the two-character body comes
  from the published size `02`. The optional sign is admitted because every gateway code below is negative and the
  probed `-24` is three characters on the wire. Letters are admitted because `ZZ` is a code the simulator itself emits.

| `RC`  | Evidence           | Meaning                                                                                                                  | Simulator                                                                                  |
|-------|--------------------|--------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| `00`  | published example  | approved                                                                                                                 | success                                                                                    |
| `-19` | published example  | "Authentication failed" (3-D Secure), correlation fields empty                                                           | **never emitted**: no cardholder authentication is simulated                               |
| `-17` | live probe         | "Access denied": bad `P_SIGN`, still signed                                                                              | bad signature, or `TIMESTAMP` outside the one-hour window                                  |
| `-24` | live probe         | "Transaction context mismatch": signed `TRTYPE=90` for an unknown `ORDER`                                                | the same case (`AzericardOutcomes.RC_TRANSACTION_CONTEXT_MISMATCH`)                        |
| `-2`  | simulator decision | completion or reversal addressing no transaction                                                                         | invented                                                                                   |
| `-3`  | simulator decision | completion or reversal not admitted (amount, currency, state)                                                            | invented                                                                                   |
| `-4`  | simulator decision | unknown or unusable `TOKEN` ([rules](stored-cards.md#rules))                                                             | invented                                                                                   |
| `-5`  | simulator decision | status inquiry after the 24-hour window                                                                                  | invented                                                                                   |
| `-6`  | simulator decision | status inquiry whose `ORDER` names more than one transaction                                                             | invented                                                                                   |
| `-1`  | simulator decision | default `RC` beside `ACTION=1`                                                                                           | `azericard.duplicate-response-code`                                                        |
| `ZZ`  | simulator decision | `ACTION=2` for a card the gateway does not accept ([test cards](test-data.md#test-cards)) and for a cancelled payer page | invented; two characters and no ISO-8583 meaning, so it reads as nobody's real issuer code |

`05`, `51`, `54`, `57`, `61` are ISO conventions, not Azericard material. `RC=113` and `RC=202` belong to "11 Money
transfer integration", a different product (JSON API on `https://testmt.azericard.com/`, fields `Merchant`, `SRN`,
`Amount`, `Cur`, `ResponseCode`, `Signature`, MD5-signed), whose table reads "113 | The status is pending, the payment
needs to be confirmed to complete transaction" and "202 | The transaction is in progress state"; they are three digits
and cannot fit `02`. **The e-Commerce gateway publishes no pending or processing outcome.**

## Status and Decision Mapping

Normalized state ([state vocabulary](../../core/README.md#common-normalized-state-vocabulary)):

| Condition                                                                        | State                                                                                                              |
|----------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------|
| awaiting the hosted form                                                         | `NOT_INITIALIZED`: the open payer page is an object of its own                                                     |
| `TRTYPE=0`, `ACTION=0`                                                           | `READY_FOR_CAPTURE`                                                                                                |
| `TRTYPE=1`, `ACTION=0`                                                           | `SUCCEEDED`                                                                                                        |
| `TRTYPE=21` closing the authorization                                            | `SUCCEEDED`                                                                                                        |
| `TRTYPE=21` below the hold with the remainder left capturable                    | `PARTIALLY_CAPTURED`                                                                                               |
| card storage with `ACTION=0` and a `TOKEN`                                       | `SUCCEEDED`                                                                                                        |
| `ACTION=2`                                                                       | `FAILED`; no `retryWithAnotherSource` for any code                                                                 |
| `ACTION=3`, attributable failure (authentication, rejected message)              | `FAILED`                                                                                                           |
| `ACTION=3` with correlation fields empty against an operation already begun      | `FAILED`                                                                                                           |
| `ACTION=1`, `6`, `7`, `8`                                                        | no stored payment: an `ORDER` trace collision is answered on the wire, and `6`, `7` and `8` are emitted by nothing |
| signature failure, correlation mismatch, unparseable body, status after 24 hours | no stored payment: each is answered on the wire                                                                    |

A payment this gateway stores is `FAILED` unless its `ACTION` is `0` (`AzericardPayment.wasApproved`,
`AzericardPayment.normalizedStatus`), so no object of this provider normalizes to `UNKNOWN`.

States this contract cannot produce:

- **`PROCESSING`**: no pending outcome is published for this gateway.
- **`CANCELLED` versus `REFUNDED`** cannot be decided from `TRTYPE`; the vendor calls both a refund. **Simulator
  decision:** a reversal of a hold that completed nothing normalizes to `CANCELLED`, a reversal of completed money to
  `REFUNDED` (`AzericardPayment.normalizedStatus`).
- **`PARTIALLY_REFUNDED`** needs partial reversal, which nothing published permits or forbids.
- An expired registration or authorization has no state; no expiry is published.
- "Registration created" and "hosted form presented" both fall under `NOT_INITIALIZED`; no registration state is
  readable before its callback.

## Error and Fault Scenarios

Observed shapes (live probe):

| Fault                                     | Answer                                                                           |
|-------------------------------------------|----------------------------------------------------------------------------------|
| bad `P_SIGN`                              | `HTTP 200`, normal shape, `ACTION=3`, `RC=-17`, `desc=Access denied`, **signed** |
| missing required field                    | `HTTP 200`, `text/html` human page, no `ACTION`, `RC` or signature               |
| stale `TIMESTAMP` with a bad signature    | answered as the signature failure; a stale timestamp alone was not observed      |
| signed `TRTYPE=90` for an unknown `ORDER` | `HTTP 200`, status JSON, `-24`, "Transaction context mismatch", signed           |

Scenarios the simulator serves:

- invalid merchant signature (`-17`), missing required field (HTML page), `TIMESTAMP` outside the one-hour window
  (`-17`, simulator decision),
- `ORDER` trace collision (`ACTION=1`), unknown or unusable `TOKEN` (`-4`),
- issuer decline `ACTION=2` with a scenario `RC`; gateway error `ACTION=3` with empty `APPROVAL`, `RRN`, `INT_REF`,
- callback with an invalid or missing `P_SIGN` (`azericard.callback-signature`), and a callback of a declined payment
  with an empty `APPROVAL`,
- status inquiry for an unknown `ORDER` (`-24`) and after the 24-hour window (`-5`),
- `5xx`, dropped connection, delay, truncated or corrupted body (core transport faults),
- XML served as `text/html`.

Scenarios the simulator does not serve:

- `ACTION=6`, `7`, `8` repeat outcomes: `AzericardOutcomes` declares `0`, `1`, `2` and `3`, and no constant and no
  scenario emits another,
- a callback with duplicate parameters, or with `AMOUNT`, `TERMINAL`, `ORDER`, `CURRENCY` or `TRTYPE` mismatched
  against the request: every field of a callback is read off the stored payment (`AzericardCallback.of`).
