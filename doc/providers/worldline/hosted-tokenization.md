# Worldline Hosted Tokenization

The hosted tokenization session, its payer page, the token it leaves, and the personas that seed tokenized cards.
Index: [README.md](README.md). Charging the token: [payments.md](payments.md#create-payment-with-stored-token).

## Create Hosted Tokenization

`POST /v2/{merchantId}/hostedtokenizations`

Response (published schema, `createHostedTokenizationResponse`):

```json
{
  "hostedTokenizationId": "2f4d08d6ddfc411e944e81c54d824a99",
  "hostedTokenizationUrl": "https://simulator.example/hostedtokenization/tokenization/form/2f4d08d6ddfc411e944e81c54d824a99",
  "partialRedirectUrl": "simulator.example//hostedtokenization/tokenization/form/2f4d08d6ddfc411e944e81c54d824a99"
}
```

- `partialRedirectUrl` is deprecated (`x-deprecated-by: hostedTokenizationUrl`) **and populated** in the published
  example: `"preprod.direct.worldline-solutions.com//hostedtokenization/tokenization/form/2f4d08d6ddfc411e944e81c54d824a99"`,
  with "You will need to add the protocol and the relevant subdomain to this URL". The simulator keeps the double slash.
- Simulator: both URLs are built from `simulator.public-base-url`.
  - `hostedTokenizationUrl` is `{public-base-url}/hostedtokenization/tokenization/form/{hostedTokenizationId}`, the
    vendor's own form path under this simulator's host.
  - `partialRedirectUrl` is the host and path of `public-base-url`, a slash, then that form path, so it keeps the double
    slash.
  - The page is served at `hostedTokenizationUrl`. Nothing promises a client that the double-slash form routes.
- `invalidTokens`, `expiredCardTokens` and `sri` are published and optional. A listed token holding a NUL is returned in
  `invalidTokens` (simulator decision).
- Lifetime: "Sessions have a maximum life span of 3 hours." Enforced.
- A scenario rule that declines the create is answered `400` `errorResponse`, `PAYMENT_PLATFORM_ERROR`, with the rule's
  code and `errors.id` `PAYMENT_PRODUCT_NOT_AVAILABLE` (inference: no decline is published for either hosted
  tokenization route, `CreateHostedTokenization.NO_DECLINE_IS_PUBLISHED_FOR_THIS_ROUTE`).

## The Hosted Tokenization Page

`GET /hostedtokenization/tokenization/form/{hostedTokenizationId}` and `POST` to the same path.

### What the Vendor Publishes

- `hostedTokenizationUrl` is where the customer goes: `partialRedirectUrl` is to be completed "before redirecting your
  customer to this URL" ([Create Hosted Tokenization](#create-hosted-tokenization)).
- The page stores a card and charges nothing. What it produces is read with `GET .../hostedtokenizations/{id}` as a
  `token` and a `tokenStatus` of `UNCHANGED`, `CREATED` or `UPDATED` ([Get Hosted Tokenization](#get-hosted-tokenization)),
  or charged by creating a payment with the `hostedTokenizationId`
  ([Create Payment With Stored Token](payments.md#create-payment-with-stored-token)).
- No page this contract was read from publishes a list of test cards. The published samples print one card,
  `************1111` expiring `1230`.
- Nothing published describes the page's fields, its look, or how it tells the embedding merchant page that the payer
  finished.

### Simulator Decisions

Every rule below is a **simulator decision**.

- **Cards.** The payer picks a card by its alias from a list: `published-1111` (the card the samples print) and every
  card fixture seeded into the run. No field takes a card number, a CVV or a holder name. The list is the one the
  control completion offers.
- **Outcomes.** Two buttons: **Store this card** (`PAID`) and **Leave without storing a card** (`ABANDONED`). No payer
  is declined, because the vendor publishes no decline for this page. Leaving ends the session at once as `EXPIRED`,
  exactly as the control completion does. At the vendor a payer who leaves lets the session time out.
- **Same path as the control route.** A `POST` asks the provider for its completion offer, builds the request through
  `HostedCompletionControl` and calls `SimulatorProvider#complete`, as
  `POST /__simulator/worldline/hosted/{id}/complete` does. The session, the token and the card left behind are the
  same.
- **Finishing.** A finished `POST` answers `200` with a short confirmation page in place. It never prints the token.
  The page sends nothing to the page that embeds it: no redirect, no `postMessage`, no callback. The merchant learns the
  result the published way, with `GET .../hostedtokenizations/{id}` or by creating a payment with the
  `hostedTokenizationId`.
- **Refusals.** Every refusal is a simulator-written HTML page.

  | Case                                                                                                   | Answer |
  |--------------------------------------------------------------------------------------------------------|--------|
  | an id no run holds                                                                                     | `404`  |
  | a session already tokenized, past its three hours, or lost to a race with another completion between this page's offer check and its own | `410`, in the control completion's words |
  | an outcome or card the page does not offer, or a store naming no card. Changes nothing                 | `422`  |

- **Test run.** The page takes no `X-Simulator-Test-Run-Id` header and needs none. `hostedTokenizationId` is 32
  random lowercase hex digits and is unique across every run, so the id in the path names exactly one session and
  its run. A create that draws an id another run holds draws again, as it does
  within one run.
- **Framing.** The vendor's page is embedded in the merchant's page, so the answer carries no `X-Frame-Options` and no
  `frame-ancestors`. It carries, in this order: `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: no-referrer` and `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline';
  form-action 'self'`. The page is one self-contained document with inline style, no script and no external resource,
  laid out for a phone. It carries no credential and no secret field.
- **Trail.** A `POST` is recorded as an inbound and an outbound `PROVIDER_API` row at the page's path, under the run
  that opened the session with `OBJECT_CORRELATION`, naming the session. A `POST` for a session no run holds is
  recorded the same way, `404` naming no session, under the run its `testRunId` query parameter names, or `UNKNOWN`,
  with no rule. A `GET` is not recorded.

## Get Hosted Tokenization

`GET /v2/{merchantId}/hostedtokenizations/{hostedTokenizationId}`

```json
{
  "token": {
    "id": "token_123",
    "card": {
      "data": {
        "cardWithoutCvv": {
          "cardNumber": "************1111",
          "expiryDate": "1230"
        }
      }
    }
  },
  "tokenStatus": "CREATED"
}
```

- `tokenStatus`: "UNCHANGED - The token has not changed", "CREATED - The token has been created", "UPDATED - The token
  has been updated".
- `isTemporary` is required on `tokenResponse` and `tokenInfo`: "Temporary tokens have a lifespan of two hours and can
  only be used once." Which requests mint one is unpublished, so every token this simulator mints is permanent and
  answers `isTemporary` `false` (`GetHostedTokenization.theTokenOf`,
  `WorldlineTokenization.A_TOKEN_OF_THIS_SIMULATOR_IS_NEVER_TEMPORARY`). Nothing here expires a token or spends it on
  one use, so neither half of that two-hour rule can be exercised.
- Both members are optional. No example of an unfinished session is published. Simulator: `200 {}` before a payer
  finishes. Session states `AWAITING_THE_PAYER` and `EXPIRED` are its own words.
- An unknown session is `404` with the unknown-payment `errorCode` and no `errors.id`
  ([Simulator Decisions](errors.md#simulator-decisions)). So is a session no payer finished within three hours, or one
  the payer left. A read past three hours moves an unfinished session to `EXPIRED`. A tokenized session past three
  hours still reads `200` with its token.
- A scenario rule that declines the read is answered as for the create
  ([Create Hosted Tokenization](#create-hosted-tokenization)).

## Seeded Personas

One persona per intent, each seeding one tokenized card (`WorldlinePersonas`). Core rules:
[Seeded Personas](../../core/fixtures-and-personas.md#seeded-personas). A fixture's `providerIds.token` is required.
`customerId` and `paymentMethodId` are refused, and only `type` `card` is accepted (`WorldlineFixtureCards`).

| Persona                                                | Intent                                      | Writes                            |
|--------------------------------------------------------|---------------------------------------------|-----------------------------------|
| `worldline-customer-with-tokenized-card`               | `a-saved-card-that-succeeds`                | `preauth-success-capture-success` |
| `worldline-tokenized-card-that-is-declined`            | `a-saved-card-that-is-declined`             | `preauth-success-capture-decline` |
| `worldline-tokenized-card-whose-capture-answer-is-lost`| `a-saved-card-whose-capture-answer-is-lost` | `capture-accepted-response-lost`  |

| What it seeds           | Value                                                                                                                     |
|-------------------------|---------------------------------------------------------------------------------------------------------------------------|
| `alias`                 | the persona's own name                                                                                                    |
| `ownerId`               | `a-shopper-worldline-holds-a-token-for` (`WorldlinePersonas.THE_OWNER`)                                                   |
| `type`                  | `card`                                                                                                                    |
| `providerIds.token`     | minted by `WorldlineIdentifiers.aToken`, the same minting a completed hosted tokenization hands back: 32 lowercase hexadecimal characters, no prefix, so `cardPaymentMethodSpecificInput.token` carries it as it stands (`WorldlinePersonas.HOW_A_TOKEN_IS_MINTED`) |
| `last4`                 | `1111`, from the published `tokenCard` sample                                                                             |
| `expMonth` / `expYear`  | `12` / `2030`, from the same sample's `expiryDate` `1230`                                                                 |
| `brand`, `funding`      | `unpublished`, because none of the pages this contract was read from publishes a test-card list and those samples carry no brand (`WorldlinePayerCards.WORLDLINE_PUBLISHES_NO_TEST_CARD_LIST_ON_THESE_PAGES`) |

Each persona mints a token of its own, so seeding one does not claim the id another needs.
