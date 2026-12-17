# Card Payment Status

## Status of an Open Reservation

Real Autra answers `ACCEPTED` to a pre-authorization, observed in production logs (live probe) and published by every
schema. The simulator answers `ACCEPTED` to an open reservation and uses `type` (`PREAUTH`) to tell it from a sale
(simulator decision): that is what the schemas publish and what the listing's headline query
`?status=ACCEPTED&type=PREAUTH` requires.

Four vocabularies name a reserved hold. Of the three guide answers, only `AUTHORIZED` is accepted by the listing filter
(published rule), and it is not chosen. Each count, date and value below is read off the published pages and the OpenAPI
document (published rule, published schema):

- `PRE_AUTHORIZED` appears on 1 page of 189 and in 0 of 274 enums.
- `AUTHORIZED` comes from "Pagamento com Cartão", the oldest acquiring page (`updatedAt 2026-01-08`, against
  `2026-09-09` for the lookup and listing), whose `CREATED` state is in no payment-status schema and whose
  `CARD_PAYMENT_*` events are in no webhook catalogue.
- `PREAUTH` is the value of `type` in every schema that declares it, never of `status`.

| Source                                   | Values                                                                                                                                  |
|------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| guide "Acquiring", "Status do pagamento" | `ACCEPTED` "Aprovado pelo adquirente. Para venda direta, é o status final feliz."; `CAPTURED` "Pré-autorização foi capturada."; `PRE_AUTHORIZED` "Limite reservado, ainda não capturado."; `DECLINED`; `VOIDED` "Cancelado/estornado." |
| guide "Payment Links", card table        | `ACCEPTED`, `CAPTURED`, `PREAUTH` "Pré-autorizado, aguardando captura ou expiração", `VOIDED`, `AUTH_REJECTED`, `CHALLENGE_REJECTED`, `SETUP_REJECTED`, `FAILED`; "a linha muda `PREAUTH` → `CAPTURED`" |
| guide "Pagamento com Cartão", "Estados" | `CREATED`, `AUTHORIZED` "O pagamento foi autorizado pela adquirência", `DECLINED`, `CAPTURED`, `VOIDED` "A transação foi cancelada antes da captura", beside "Nem toda autorização resulta em captura automática": `AUTHORIZED` is this page's reserved hold |
| pre-authorization and capture `200`      | `status` is `{"type": "string", "example": "ACCEPTED"}`, no enum                                                                        |
| listing `status` filter                  | "Aceitos: PENDING, ACCEPTED, AUTHORIZED, APPROVED, CAPTURED, VOIDED, PARTIALLY_VOIDED, REFUND_PENDING, PARTIAL_REFUND_PENDING, REFUNDED, SETTLED, PAID, NOT_FOUND, FAILED, ERROR, EXPIRED, DECLINED. Valor desconhecido → `400 INVALID_STATUS`." — seventeen, without `PRE_AUTHORIZED` |
| listing endpoint description             | "Caso de uso principal: descobrir **quais pré-autorizações ainda estão abertas** (`?status=ACCEPTED&type=PREAUTH`) para cancelá-las via *Void payment*" |
| void response, closed enum               | `VOIDED`, `PARTIALLY_VOIDED`, `REFUND_PENDING`, `PARTIAL_REFUND_PENDING`                                                                |
| lookup, **open**                         | the same seventeen; "Trate valores desconhecidos como "outro" (a lista pode crescer)."                                                   |

## Normalization

The native values are Autra's; the mapping is this project's.

| Native                                        | Normalized                                  |
|-----------------------------------------------|---------------------------------------------|
| a reservation nothing has closed, whatever its native status | `READY_FOR_CAPTURE`: `AutraPayment.normalizedStatus` checks typed `PREAUTH`, an `AUTHORIZATION` and no `CAPTURE` on its ledger, nothing stamped `hold_released_at`, before the native word (simulator decision) |
| `ACCEPTED` on anything else                   | `SUCCEEDED`                                 |
| `CAPTURED`                                    | `SUCCEEDED`                                 |
| `VOIDED`, nothing captured                    | `CANCELLED`                                 |
| `VOIDED` / `PARTIALLY_VOIDED` of captured money | `REFUNDED` / `PARTIALLY_REFUNDED`         |
| `DECLINED`, `AUTHORIZER_REJECTED` in `errors[]` | `FAILED`                                  |
| `REFUND_PENDING`, `PARTIAL_REFUND_PENDING`    | `UNKNOWN` (no case in `AutraPayment.normalizedStatus`) |
| unrecognized                                  | `UNKNOWN`                                   |

A card payment here is stored at five of the seventeen: `ACCEPTED`, `CAPTURED`, `VOIDED`, `PARTIALLY_VOIDED`,
`DECLINED`. The other twelve have no card flow here.

## Pending Reversals

Autra publishes `REFUND_PENDING` and `PARTIAL_REFUND_PENDING` on the void alone, resolved later by
`acquiring.financial_cycle` by `rrn`, whose payload is published nowhere, and never says which status a resolved reversal
lands on. So no path here writes either status: a void is answered settled or refused. `PROCESSING_THEN_TERMINAL` exists
only on the [Pix Banking reversal](../pix-banking/reversals.md#scenarios).
