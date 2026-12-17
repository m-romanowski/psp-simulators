# Grow Test Data

## Fixtures

A grow fixture carries the card facts and the scenario it names and no provider-native id: `providerIds` reads no key.
A seeded `token` is refused `422`, because `createTransactionWithToken` answers `140` for a `cardToken` no saved
process minted; `customerId` and `paymentMethodId` are refused with their own reasons. Any fixture `type` is accepted
(`GrowFixtureCards.PAYMENT_METHOD_FIELDS`; core rules: [Fixtures](../../core/fixtures-and-personas.md#fixtures)).

## Seeded Personas

Grow publishes **no persona for any intent**, and the catalogue says so per intent rather than offering one
(`GrowPersonas.NO_INSTRUMENT_A_PERSONA_COULD_SEED`). Grow reads no provider-native id ([Fixtures](#fixtures)), so no
persona has an instrument to seed: a `cardToken` is minted only where a hosted process saved a card
(`GrowFixtureCards.A_CARD_TOKEN_IS_MINTED_BY_A_SAVED_PROCESS`). A test run of this provider starts with nothing to pay
with.

| Fact                                                                                          | Why                                                                              |
|-----------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------|
| Instead: press the preset on the Scenarios screen, then take a card through the hosted process | the only path Grow publishes to a `cardToken`                                    |
| The `cardToken` that process mints is printed on the process object as `relatedObjects.cardToken` | the callback to the merchant's own endpoint is the only place it reaches the wire and the trail withholds it, so the Payments screen is where a tester reads the value `createTransactionWithToken` and `getTokenTransactionsByExternalIdentifiers` require (`GrowProcessObject.THE_TOKEN_A_SAVED_PROCESS_MINTED_IS_READ_FROM_ITS_OBJECT`) |
| A tester who only clicks reaches both token routes without reading that value                  | the wizard and the **Look a payment up** screen suggest the cards this run saved ([Starting a Token Charge from the Wizard](token-charges.md#starting-a-token-charge-from-the-wizard), [On the "Look a payment up" Screen](token-charges.md#on-the-look-a-payment-up-screen)) |
