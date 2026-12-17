# Stripe Generic Flow

Simulator call examples (**decision**).

## Configure the Run

Set `BASE=http://localhost:8080`, `SK=sk_test_StripeFlow`, `PK=pk_test_StripeFlow`.
[Account settings and credential resolution](README.md#account-settings):

```sh
curl -X PUT "$BASE/__simulator/stripe/config" -H 'Content-Type: application/json' -d '{
  "testRunId":"stripe-flow",
  "clock":{"fixedNow":"2026-11-01T09:00:00Z"},
  "accounts":[{"accountId":"merchant-1","configuration":{
    "secretKey":"sk_test_StripeFlow","publishableKey":"pk_test_StripeFlow",
    "captureWindow":"PT2H","apiVersion":"2026-10-28.endive"}}]
}'
```

## Save a Card, Then Charge It

| Step | Variables from the response | Details |
|---|---|---|
| Create Customer | `CUSTOMER=id` | [Customers](payment-lifecycle.md#customers) |
| Create SetupIntent | `SETUP=id`, `CLIENT_SECRET=client_secret` | [SetupIntents](payment-lifecycle.md#setupintents), [selection](payment-methods.md#payment-method-selection) |
| Confirm SetupIntent | `METHOD=payment_method` | [Client access](client-keys.md#publishable-key), [test-id copies](payment-methods.md#inline-methods-and-test-id-copies) |
| Retrieve and list the saved method | — | [PaymentMethods](payment-methods.md#paymentmethods) |
| Charge the saved method | — | [PaymentIntents](payment-lifecycle.md#paymentintents), [off-session validation](errors.md#confirmation-errors) |

```sh
curl "$BASE/v1/customers" -u "$SK:" -d email=payer@example.com
curl "$BASE/v1/setup_intents" -u "$SK:" -d customer="$CUSTOMER" \
  -d usage=off_session -d 'allowed_payment_method_types[]=card'
curl "$BASE/v1/setup_intents/$SETUP/confirm" -u "$PK:" \
  -d client_secret="$CLIENT_SECRET" -d payment_method=pm_card_visa
curl "$BASE/v1/payment_methods/$METHOD" -u "$SK:"
curl -G "$BASE/v1/customers/$CUSTOMER/payment_methods" -u "$SK:" -d type=card
curl "$BASE/v1/payment_intents" -u "$SK:" -d amount=1000 -d currency=usd \
  -d customer="$CUSTOMER" -d payment_method="$METHOD" -d confirm=true -d off_session=true
```

Alternatives to the published test id: [inline card data](payment-methods.md#inline-methods-and-test-id-copies), or a
[fixture](payment-methods.md#paymentmethods) followed by confirm with `payment_method=pm_flow_fixture`:

```sh
curl "$BASE/__simulator/stripe/fixtures/payment-methods" -H 'Content-Type: application/json' -d '{
  "testRunId":"stripe-flow","merchantId":"merchant-1","ownerId":"payer","type":"card",
  "alias":"saved-card","card":{"brand":"visa","last4":"4242","expMonth":12,"expYear":2030,"funding":"credit"},
  "providerIds":{"paymentMethodId":"pm_flow_fixture"}
}'
```

[Independent setup/charge controls](payment-lifecycle.md#where-the-outcome-lives); repeat the charge with `amount=1200`:

```sh
curl "$BASE/__simulator/stripe/scenarios" -H 'Content-Type: application/json' -d '{
  "testRunId":"stripe-flow","priority":100,
  "match":{"operation":"POST /v1/setup_intents/{id}/confirm"},
  "action":{"type":"FIXED_SUCCESS"}
}'
curl "$BASE/__simulator/stripe/scenarios" -H 'Content-Type: application/json' -d '{
  "testRunId":"stripe-flow","priority":100,
  "match":{"operation":"POST /v1/payment_intents","amount":"1200"},
  "action":{"type":"TERMINAL_FAILURE","providerCode":"insufficient_funds"}
}'
```

| Example read | Result |
|---|---|
| Charge `1000` | `succeeded`, `amount_received=1000`, `latest_charge` id |
| Charge `1200` under the rule | [Insufficient-funds error](test-data.md#test-cards); retrievable `requires_payment_method` intent; saved setup/method retained |

## Authorize, Capture or Release

For each alternative create a separate intent. Read `INTENT=id`, `PAYMENT_SECRET=client_secret` from create;
read `CHARGE=latest_charge` from the merchant's secret-key retrieve. [Client response fields](client-keys.md#publishable-key).

```sh
curl "$BASE/v1/payment_intents" -u "$SK:" -d amount=1000 -d currency=usd \
  -d customer="$CUSTOMER" -d capture_method=manual -d 'allowed_payment_method_types[]=card'
curl "$BASE/v1/payment_intents/$INTENT/confirm" -u "$PK:" \
  -d client_secret="$PAYMENT_SECRET" -d payment_method="$METHOD"
curl "$BASE/v1/payment_intents/$INTENT" -u "$SK:"
```

[Capture/cancel semantics](payment-lifecycle.md#paymentintents); examples:

| Alternative | Server call or control call | Server read |
|---|---|---|
| Authorization | Secret-key retrieve | `requires_capture`, `amount_capturable=1000`, `amount_received=0`, `latest_charge` id; use that id as `CHARGE` |
| Full capture | `POST /v1/payment_intents/$INTENT/capture`, empty body | `succeeded`, received `1000`, capturable `0`; Charge captured `1000`, `captured=true` |
| Partial, then final | Capture `amount_to_capture=300&final_capture=false`, then `amount_to_capture=250&final_capture=true` | After first: capturable `700`; after final: received `550`, capturable `0`; Charge amount `1000`, captured `550` |
| Release | `POST /v1/payment_intents/$INTENT/cancel` | `canceled`, received/capturable `0` |
| Expiry | `POST /__simulator/stripe/clock/advance`, `{"testRunId":"stripe-flow","advanceBy":"PT2H"}` | [Expired hold](payment-lifecycle.md#paymentintents) |

```sh
curl -X POST "$BASE/v1/payment_intents/$INTENT/capture" -u "$SK:"
curl "$BASE/v1/charges/$CHARGE" -u "$SK:"
```

## Reconcile a Lost Response and Expand a Read

Use a separate authorization. [Fault reconciliation](payment-lifecycle.md#status-mapping), [idempotency](request-handling.md#idempotency),
[expansion](expansion.md):

```sh
curl "$BASE/__simulator/stripe/scenarios/presets" -H 'Content-Type: application/json' \
  -d '{"testRunId":"stripe-flow","preset":"capture-accepted-response-lost"}'
curl -X POST "$BASE/v1/payment_intents/$INTENT/capture" -u "$SK:" -H 'Idempotency-Key: flow-capture'
curl "$BASE/v1/payment_intents/$INTENT" -u "$SK:"
curl -X POST "$BASE/v1/payment_intents/$INTENT/capture" -u "$SK:" -H 'Idempotency-Key: flow-capture'
curl -G "$BASE/v1/payment_intents/$INTENT" -u "$SK:" \
  -d 'expand[]=customer' -d 'expand[]=payment_method' -d 'expand[]=latest_charge'
```
