# Acquiring Idempotency

Acquiring has no idempotency header. Its `orderId` policy differs by endpoint. Pix Banking keys:
[immediate charges](../pix-banking/charges.md#immediate-charges) use the `idempotencyKey` request field as a true
idempotency key; [reversals](../pix-banking/reversals.md#idempotency) use that field and the `Idempotency-Key` header as a
current-state idempotency key.

| Endpoint          | Published rule                                                                                                                                                                                                                                                                                     | Conflict                                                                     | Simulator                                                                           |
|-------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| sale              | "Se um pagamento com o mesmo `orderId` já estiver `ACCEPTED` ou `CAPTURED`, retorna `409` sem criar um novo débito."                                                                                                                                                                               | `409 ORDER_ALREADY_APPROVED`, "this orderId already has an approved payment" | no claim; refuses only once an `ACCEPTED` or `CAPTURED` payment holds the `orderId` |
| pre-authorization | "com escopo por merchant (`documentId`) dentro do seu tenant"; "A ordem é reivindicada **antes** da chamada ao adquirente"; "Tentativas que terminaram em falha (`FAILED`/`ERROR`/`EXPIRED`) liberam o `orderId` para reuso"; "**Sem `orderId`** (ausente ou vazio) a idempotência fica desligada" | `409 ORDER_ALREADY_PREAUTHORIZED`                                            | claims before the acquirer; a failure releases the key                              |
| Pix Checkout      | "Não é tecnicamente uma chave de idempotência (a API não bloqueia 2 Pix com mesmo `orderId` hoje)"; "**Bloqueie duplo-clique no botão 'Pagar'** no front"                                                                                                                                          | none                                                                         | two checkouts give two `pixId`s; no keyed exchange recorded                         |

Consequences of the sale's rule:

- a declined sale leaves the `orderId` free; two concurrent sales are both charged;
- an `orderId` held by a **live reservation is refused**, because a reservation answers `ACCEPTED` and the rule names
  that status (published rule); one whose hold was captured is refused for the same reason;
- a zero-dollar card validation at `ACCEPTED` refuses a later sale under its `orderId` too, although it took no money:
  the rule is keyed on the status and not on whether anything was charged (published rule);
- nothing in the 189 pages admits a sale under an `orderId` a reservation holds — 11 pages mention `orderId`, and the
  sale route's rule and its `409` description ("`orderId` já possui um pagamento aprovado") are the only statements of
  the condition.

`MSG_GENERAL_ERROR` on pre-authorization: "retente com o **mesmo `orderId`**".

The partial index `autra_payment_by_approved_order` (`V67`) is defined on exactly `native_status in ('ACCEPTED',
'CAPTURED')`, the predicate this route queries. Whether the planner uses it is not claimed: the two values are bound as
parameters rather than inlined, so the implication is not provable at plan time (inference).

The simulator's key declaration names `orderId` once, in the pre-authorization's role; sale rows appear on the Retries
screen under that role.

The `409` **carries no payment identity** (published example):

```json
{
  "errors": [
    {
      "code": "ORDER_ALREADY_APPROVED",
      "msg": "this orderId already has an approved payment"
    }
  ]
}
```

Autra publishes no lookup by `orderId`, so a merchant that loses a sale's response has no published way back except the
`acquiring.financial_transaction` webhook's `orderId`. Simulator: the refusal is recorded as `DUPLICATE_KEY_REFUSAL` with
`providerObjectId` set to the approved payment, so the Retries screen shows it; nothing on the wire does.
