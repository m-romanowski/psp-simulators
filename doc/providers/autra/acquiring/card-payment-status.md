# Card Payment Status

## Status of an Open Reservation

Real Autra answers `ACCEPTED` to a pre-authorization, observed in production logs (live probe) and published by every
schema.

The status of an open reservation is published in the **eight** places tabled below, which do not agree. The simulator
answers `ACCEPTED` to an open reservation and leans on `type` to tell it from a sale (simulator decision), because that
is what the schemas publish and what the listing's own headline query requires.

Four vocabularies name a reserved hold, and three of them name it something: `PRE_AUTHORIZED` in the "Acquiring"
guide, `PREAUTH` in the "Payment Links" guide, `AUTHORIZED` in the "Pagamento com Cartão" guide, and `ACCEPTED` in
every schema. Of the three guide answers, two are not accepted by the listing's own filter; `AUTHORIZED` is (published
rule), and it loses on three measurements:

- `PRE_AUTHORIZED` appears on 1 page of 189 and in 0 of 274 enums (published example count).
- "Pagamento com Cartão" is the oldest acquiring page, `updatedAt 2026-01-08`, against `2026-09-09` for the lookup
  and the listing (published metadata); its `CREATED` state appears in **no payment-status schema anywhere** — its one
  schema occurrence in the whole corpus is an `eventType` enum on the payment-links read (published example); and its
  `CARD_PAYMENT_*` event names appear on that one page of 189 and in no webhook catalogue, where
  `outbound-webhooks` publishes `acquiring.*` and `card.*` instead (published rule).
- `PREAUTH` is the value of `type` in every schema that declares it, never of `status` (published rule).

| Source                                   | Values                                                                                                                                  |
|------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| guide "Acquiring", "Status do pagamento" | `ACCEPTED` "Aprovado pelo adquirente. Para venda direta, é o status final feliz."; `CAPTURED` "Pré-autorização foi capturada. Status final feliz para o fluxo pré-auth."; `PRE_AUTHORIZED` "Limite reservado, ainda não capturado."; `DECLINED` "Recusado pelo adquirente (saldo, fraude, etc.)."; `VOIDED` "Cancelado/estornado." |
| guide "Payment Links", card table        | `ACCEPTED`, `CAPTURED`, `PREAUTH` "Pré-autorizado, aguardando captura ou expiração", `VOIDED`, `AUTH_REJECTED`, `CHALLENGE_REJECTED`, `SETUP_REJECTED`, `FAILED`; and "a linha muda `PREAUTH` → `CAPTURED`" |
| guide "Pagamento com Cartão", "Estados" | `CREATED`, `AUTHORIZED` "O pagamento foi autorizado pela adquirência", `DECLINED`, `CAPTURED`, `VOIDED` "A transação foi cancelada antes da captura", beside "Nem toda autorização resulta em captura automática" — so `AUTHORIZED` **is** this page's reserved hold, and it is one of the seventeen the listing accepts |
| pre-authorization and capture `200`      | `status` is `{"type": "string", "example": "ACCEPTED"}`, no enum, on both |
| listing `status` filter                  | "Aceitos: PENDING, ACCEPTED, AUTHORIZED, APPROVED, CAPTURED, VOIDED, PARTIALLY_VOIDED, REFUND_PENDING, PARTIAL_REFUND_PENDING, REFUNDED, SETTLED, PAID, NOT_FOUND, FAILED, ERROR, EXPIRED, DECLINED. Valor desconhecido → `400 INVALID_STATUS`." — seventeen, without `PRE_AUTHORIZED` |
| listing endpoint description             | "Caso de uso principal: descobrir **quais pré-autorizações ainda estão abertas** (`?status=ACCEPTED&type=PREAUTH`) para cancelá-las via *Void payment*" |
| void response, closed enum               | `VOIDED`, `PARTIALLY_VOIDED`, `REFUND_PENDING`, `PARTIAL_REFUND_PENDING`                                                                |
| lookup, **open**                         | "Valores usuais: PENDING, ACCEPTED, AUTHORIZED, APPROVED, CAPTURED, VOIDED, PARTIALLY_VOIDED, REFUND_PENDING, PARTIAL_REFUND_PENDING, REFUNDED, SETTLED, PAID, FAILED, ERROR, EXPIRED, DECLINED, NOT_FOUND. Trate valores desconhecidos como "outro" (a lista pode crescer)." |

## Normalization

The native values are Autra's; the mapping is this project's. That an open reservation's native status is `ACCEPTED` is
an invariant this provider maintains at the one site that takes a reservation, not one the store enforces: no row
constraint can see the operation list, so a row could be written with the two disagreeing and the normalization would
still answer `READY_FOR_CAPTURE` off the reservation (simulator decision).

| Native                                        | Normalized                                  |
|-----------------------------------------------|---------------------------------------------|
| a reservation nothing has closed, whatever its native status | `READY_FOR_CAPTURE`: `AutraPayment.normalizedStatus` answers this from the reservation itself — typed `PREAUTH`, an `AUTHORIZATION` and no `CAPTURE` on its ledger, nothing stamped `hold_released_at` — before it reads the native word at all |
| `ACCEPTED` on anything else                   | `SUCCEEDED`                                 |
| `CAPTURED`                                    | `SUCCEEDED`                                 |
| `VOIDED`, nothing captured                    | `CANCELLED`                                 |
| `VOIDED` / `PARTIALLY_VOIDED` of captured money | `REFUNDED` / `PARTIALLY_REFUNDED`         |
| `DECLINED`, `AUTHORIZER_REJECTED` in `errors[]` | `FAILED`                                  |
| `REFUND_PENDING`, `PARTIAL_REFUND_PENDING`    | `UNKNOWN`: `AutraPayment.normalizedStatus` has a case for neither |
| unrecognized                                  | `UNKNOWN`                                   |

A card payment of this simulator is stored at five of the seventeen: `ACCEPTED`, `CAPTURED`, `VOIDED`,
`PARTIALLY_VOIDED`, `DECLINED`. The other twelve have no card flow here — `PENDING`, `AUTHORIZED`, `APPROVED`,
`SETTLED`, `PAID`, `FAILED`, `ERROR`, `EXPIRED`, `REFUNDED`, `NOT_FOUND`, `REFUND_PENDING` and
`PARTIAL_REFUND_PENDING`. A card session's statuses are not in this vocabulary
([Card Session Creation](card-sessions.md#simulator)).

## Pending Reversals

Autra publishes `REFUND_PENDING` and `PARTIAL_REFUND_PENDING` on the void endpoint alone, as "aceito para análise" with
the definitive result arriving later on the `acquiring.financial_cycle` webhook, correlated by `rrn`. It publishes that
payload nowhere and never says which status a resolved reversal lands on, so no path of this simulator writes either
status and a void here is answered as settled or refused.

A `PROCESSING_THEN_TERMINAL` rule naming any operation other than the Pix Banking reversal POST is refused on
`match.operation` with the core's generic refusal, which names the reversal POST as the only operation that reports a
processing state ([Scenarios](../pix-banking/reversals.md#scenarios)).
