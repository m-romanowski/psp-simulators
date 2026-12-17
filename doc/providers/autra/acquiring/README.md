# Autra Acquiring

Card payments through Dock behind Autra, and Pix Checkout. OAuth: [Authentication and Transport](../authentication.md).
Settings: [Account Settings](../README.md#account-settings).

| Question                                                                                     | File                                                   |
|----------------------------------------------------------------------------------------------|--------------------------------------------------------|
| Card session, hosted card page, SDK result, `tokenize-card`                                  | [card-sessions.md](card-sessions.md)                   |
| Payment-method fixtures, seeded personas                                                     | [test-data.md](test-data.md)                           |
| Where a decline lives, initialize, sale, pre-authorization, capture, void                    | [card-payments.md](card-payments.md)                   |
| Which status an open hold answers, the status vocabularies, normalization                    | [card-payment-status.md](card-payment-status.md)       |
| `GET` one payment, list payments, Look a payment up, Read back                               | [payment-reads.md](payment-reads.md)                   |
| Pix initialize, Pix Checkout, payer step, `settle`                                            | [pix-checkout.md](pix-checkout.md)                     |
| Webhook headers, signature, envelope, events, retry plan                                     | [webhooks.md](webhooks.md)                             |
| Amounts, currencies, `documentId`, `trackingNumber` / `nsu`, `paymentID` / `paymentId`        | [identifiers.md](identifiers.md)                       |
| `orderId` and the `409`s                                                                      | [idempotency.md](idempotency.md)                       |
| Error shapes, codes, `5xx`, issuer detail, scenario decline codes                            | [errors.md](errors.md)                                 |

## Routes

| Route                                                  | Main deviation                              | File                                                                  |
|--------------------------------------------------------|---------------------------------------------|-----------------------------------------------------------------------|
| `POST /v1/oauth/token`                                 | reference shape by default, settings reach the guide's | [OAuth](../authentication.md#oauth)                          |
| `POST /v1/acquiring/card-sessions`                     | statuses are the simulator's                | [Card Session Creation](card-sessions.md#card-session-creation)       |
| `GET`/`POST /tokenize/sessions/{hostedCardSessionId}`  | token in the query; result printed on the page | [Hosted Card Page](card-sessions.md#hosted-card-page)                 |
| `POST /v1/acquiring/tokenize-card`                     | not served                                  | [Tokenize Card](card-sessions.md#tokenize-card)                       |
| `POST /v1/acquiring/payments/initialize`               | merchant's document (live probe)            | [Payment Initialize](card-payments.md#payment-initialize)             |
| `POST /v1/acquiring/payments`                          | decline status per setting                  | [Direct Sale](card-payments.md#direct-sale-with-tokenized-card)       |
| `POST /v1/acquiring/payments/pre-authorization`        | request shape per setting                   | [Pre-Authorization](card-payments.md#pre-authorization)               |
| `POST /v1/acquiring/payments/{paymentId}/capture`      | body and answer inferred                    | [Capture](card-payments.md#capture-pre-authorization)                 |
| `POST /v1/acquiring/payments/{paymentId}/void`         | never pending                               | [Void](card-payments.md#void-and-cancellation)                        |
| `GET /v1/acquiring/payments/{paymentId}`               | `maskedCard` never answered                 | [Payment Lookup](payment-reads.md#payment-lookup)                     |
| `GET /v1/acquiring/payments`                           | `to` default + 1 s                          | [Payment Listing](payment-reads.md#payment-listing)                   |
| `POST /v1/acquiring/pix/initialize`                    | `code` constant                             | [Initialize Pix Session](pix-checkout.md#initialize-pix-session)      |
| `POST /v1/acquiring/pix/checkout`                      | `qrCode` not a BR Code                      | [Create Pix Checkout](pix-checkout.md#create-pix-checkout)            |
| acquiring webhooks                                     | Pix only                                    | [Acquiring Webhooks](webhooks.md)                                     |
