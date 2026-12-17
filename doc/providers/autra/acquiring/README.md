# Autra Acquiring

Card payments through Dock behind Autra, and Pix Checkout. OAuth and transport are shared with Pix Banking:
[Authentication and Transport](../authentication.md). Routes and account settings: [Autra index](../README.md).

| Question                                                                                     | File                                                   |
|----------------------------------------------------------------------------------------------|--------------------------------------------------------|
| Create a card session, the hosted card page, the SDK result, `tokenize-card`, seeded personas | [card-sessions.md](card-sessions.md)                   |
| Where a decline lives, initialize, sale, pre-authorization, capture, void                    | [card-payments.md](card-payments.md)                   |
| Which status an open hold answers, the status vocabularies, normalization                    | [card-payment-status.md](card-payment-status.md)       |
| `GET` one payment, list payments, the Look a payment up screen and the Read back tab          | [payment-reads.md](payment-reads.md)                   |
| Pix initialize, Pix Checkout, payer step, `settle`                                            | [pix-checkout.md](pix-checkout.md)                     |
| Webhook headers, signature, envelope, events, retry plan                                     | [webhooks.md](webhooks.md)                             |
| Amounts, currencies, `documentId`, `trackingNumber` / `nsu`, `paymentID` / `paymentId`        | [identifiers.md](identifiers.md)                       |
| `orderId` and the `409`s                                                                      | [idempotency.md](idempotency.md)                       |
| Error shapes, codes, `5xx`, issuer detail, scenario decline codes                            | [errors.md](errors.md)                                 |
