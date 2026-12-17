# Tranzila Test Data

Index: [README.md](README.md).

## Fixtures

`providerIds.token` is required: the value a request sends as `card_number` in place of the card number, letters and
digits, 8 to 19 of them, at least one a letter. `customerId` and `paymentMethodId` are refused. Only `type` `card` with
card facts is accepted, and `brand` must be one of the payment page's six card types (`TranzilaFixtureCards`, core
rules: [Fixtures](../../core/fixtures-and-personas.md#fixtures)).

## Seeded Personas

One persona per intent, each seeding one card fixture (`TranzilaPersonas`). Core rules:
[Seeded Personas](../../core/fixtures-and-personas.md#seeded-personas).

| Intent                                      | Persona                                     | Preset                            | What a tester gets                                                                                                  |
|---------------------------------------------|---------------------------------------------|-----------------------------------|---------------------------------------------------------------------------------------------------------------------|
| `a-saved-card-that-succeeds`                | `tranzila-token-that-is-forced`             | `preauth-success-capture-success` | "A token this run will hold with a J5 and force."                                                                   |
| `a-saved-card-that-is-declined`             | `tranzila-token-whose-force-is-declined`    | `preauth-success-capture-decline` | "A token this run will hold with a J5 and then decline 004 on the force."                                           |
| `a-saved-card-whose-capture-answer-is-lost` | `tranzila-token-whose-force-answer-is-lost` | `capture-accepted-response-lost`  | "A token whose force this run drops the connection on, so the caller never learns whether the money moved."        |

Every persona's fixture: alias = persona name, owner `a-card-holder-tranzila-holds-a-token-for`, type `card`, `visa`,
`last4` `4245`, expiry `07/2030`, funding `unpublished`, "because tranzila publishes none". Brand and last four are the
published create example's. The expiry is the simulator's. `providerIds.token` is minted in the simulator's
[token format](card-api.md#create-a-credit-card-transaction) for last four `4245` (`TranzilaPersonas.HOW_A_TOKEN_IS_MINTED`,
`TranzilaIdentifiers.aTokenFor`).
