# Test Data

## Fixtures

A fixture names a stored card by `providerIds.token` (`tokenData.slugToken`) and `providerIds.paymentMethodId`
(`tokenData.slugStoredCard`), at least one of the two, as the [Payer Step](card-sessions.md#payer-step) hands them back. Nothing is
stored provider-side. `customerId` is refused, and only `type` `card` is accepted (`AutraFixtureCards`; core rules:
[Fixtures](../../../core/fixtures-and-personas.md#fixtures)).

## Seeded Personas

One persona per intent, each seeding one stored card (`AutraPersonas`). Core rules:
[Seeded Personas](../../../core/fixtures-and-personas.md#seeded-personas).

| Persona                                             | Intent                                      | Writes                            |
|-----------------------------------------------------|---------------------------------------------|-----------------------------------|
| `autra-br-card-payer-that-succeeds`                 | `a-saved-card-that-succeeds`                | `preauth-success-capture-success` |
| `autra-br-card-payer-that-is-declined`              | `a-saved-card-that-is-declined`             | `preauth-success-capture-decline` |
| `autra-br-card-payer-whose-capture-answer-is-lost`  | `a-saved-card-whose-capture-answer-is-lost` | `capture-accepted-response-lost`  |

| What it seeds                   | Value                                                                                                             |
|---------------------------------|-------------------------------------------------------------------------------------------------------------------|
| `alias`                         | the persona's own name                                                                                            |
| `ownerId`                       | `a-payer-autra-holds-slugs-for` (`AutraPersonas.THE_OWNER`)                                                       |
| `type`                          | `card`                                                                                                            |
| `providerIds.token`             | `tokenData.slugToken`                                                                                             |
| `providerIds.paymentMethodId`   | `tokenData.slugStoredCard`                                                                                        |
| both slugs                      | 16 uppercase hex characters each, minted by `TokenizeOnTheHostedPage.aSlug`, as the hosted card page mints them for a card naming no slug of its own (`AutraPersonas.HOW_THE_SLUGS_ARE_MINTED`) |
| `brand` / `last4`               | `VISA` / `1111`, from the `AutraCardTokenizedResult` example                                                      |
| `expMonth` / `expYear`          | `12` / `2030`, from the same example                                                                              |
| `funding`                       | `unpublished`: Autra publishes no test cards (`AutraPayerCards.AUTRA_PUBLISHES_NO_TEST_CARDS`)                     |

Each persona mints a fresh pair of slugs, so seeding one does not claim the ids another needs.
