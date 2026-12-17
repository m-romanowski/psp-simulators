# Fixtures and Personas

Stored instruments a test run starts with: a payment-method fixture seeded directly, or a persona that seeds one with
the rules that decide its fate. Payments, processes and authorizations are not seeded: drive them through the provider
routes.

## Fixtures

`POST`, `GET /__simulator/{provider}/fixtures/payment-methods` and `DELETE .../payment-methods/{fixtureId}`.

- The core owns the `fx_...` id, `merchantId`, `ownerId`, `type`, `alias` and the card facts (`brand`, `last4`,
  `expMonth`, `expYear`, `funding`). `last4` must be exactly four digits, so a PAN there is `400`. No fixture holds a
  PAN or a CVC.
- A fixture value holding a NUL, in any of those, a `providerIds` value or `defaultScenario`, is `400`. Removing a
  fixture by an id holding one finds no fixture.
- `providerIds` keys each provider reads. A key it does not read is `422`:

| Provider    | Reads                                                 |
|-------------|-------------------------------------------------------|
| `grow`      | nothing. A seeded `cardToken` would be refused `140`  |
| `azericard` | `token` (required), exactly 28 characters, which becomes a stored card. A run holds one stored card per `token`, and a second is `422` |
| `stripe`    | `paymentMethodId` (required) and `customerId`         |
| `autra`     | `token` and `paymentMethodId`, either or both. Stores nothing provider-side. The payer step hands the pair back |
| `worldline` | `token` (required)                                    |

- `type` is `card`, `wallet` or `psp-token`, and a provider refuses the kinds it carries nothing for: `autra`,
  `worldline` and `azericard` take `card` only, `stripe` takes `card` and `wallet` (as `paypal`) and refuses
  `psp-token` (`doc/providers/stripe/README.md`, "PaymentMethods"), and `grow` reads no `providerIds` and refuses no kind.
- `merchantId` must name an account the run configures for that provider on `stripe` and `azericard`, because each
  resolves a stored card through the account that holds it. The core does not check it: which values a `providerIds`
  key can be served with is the provider's own to decide.
- One fixture of a provider and run claims a `providerIds` value, and the `alias` the same way: a second naming it is
  `409` (`kernel/fixture/Seeding.java`, `Claimed`). The one exception is a key the provider declares as naming the owner
  an instrument belongs to rather than the instrument itself, `stripe` `customerId`
  (`ProviderPaymentMethodFields.keysThatNameAnOwner`); many fixtures of a run may name one value under it. A provider
  claiming its own object besides refuses in its own words, which is why the `azericard` row above reads `422` and not
  `409`.
- `defaultScenario` names a rule the run already holds. An unknown name is `422`. The rule fires through
  `match.paymentMethodId`.

## Seeded Personas

`GET /__simulator/{provider}/personas` is the catalogue, `POST .../personas/preview` shows what a persona would write,
and `POST .../personas` writes it. Screens: `GET /ui/personas` and `POST /ui/personas/seed`, which previews until
`confirm` is sent.

- The core defines persona intents. A provider publishes at most one persona per intent, and says in its own words why
  it has none for the others.
- A persona writes its presets' rules and one payment-method fixture, into one run, in one press. Its identity is its
  fixture's alias. It has no state of its own: what it creates are ordinary rules and fixtures.
- `200` catalogue and preview, `201` seeded, `400` no persona or account, `404` unknown name or provider, `409` the run
  already holds the instrument, `422` a preset the provider cannot express.
- A seed writes its rules and every instrument in one transaction, so a refused one leaves none behind.

The intents (`PersonaIntent`), and the preset each persona for one writes:

| Intent                                      | What a tester gets                                                                | Preset it writes                  |
|---------------------------------------------|-----------------------------------------------------------------------------------|-----------------------------------|
| `a-saved-card-that-succeeds`                | an instrument the provider holds and then captures without a hitch                | `preauth-success-capture-success` |
| `a-saved-card-that-is-declined`             | an instrument whose capture the provider declines                                 | `preauth-success-capture-decline` |
| `a-saved-card-whose-capture-answer-is-lost` | an instrument whose capture the provider takes and never answers                  | `capture-accepted-response-lost`  |

- Which personas a provider publishes, the ids each mints and the card facts each seeds are in that provider's own
  file, under "Seeded Personas". `grow` publishes none for any intent, and that file says why.
- `merchantId` names the account the persona's instruments belong to, because a provider answers for a stored
  instrument only through the key that account is addressed with
  (`PersonaAdmission.A_PERSONA_IS_SEEDED_INTO_AN_ACCOUNT`).
- A persona name has the shape of a preset name, `[a-z][a-z0-9-]{0,63}`
  (`DeclaredPersona.A_PERSONA_IS_NAMED_THE_WAY_A_PRESET_IS`).
- A persona seeds at least one instrument and never two under one alias, so pressing it twice can be told from
  pressing it once (`DeclaredPersona.A_PERSONA_SEEDS_AN_INSTRUMENT`, `TWO_INSTRUMENTS_UNDER_ONE_ALIAS`).
- The preview mints nothing. For an id the provider mints when the persona is created, it cannot foresee the `409` for
  a value the run already claims, and names those keys in `theRefusalThisPlanCannotForesee`
  (`PersonaAdmission.A_PROVIDER_MINTS_ITS_IDS_WHEN_THE_PERSONA_IS_CREATED`,
  `theProviderNativeKeysAPlanCannotCompare`). A key whose value the persona publishes rather than mints is left out of
  that sentence, because the value is known in advance (`PersonaFixture.theIdsItPublishes`), so a persona
  carrying no minted key of its own states no such refusal at all. An alias the run already holds the preview does
  foresee, in `theRunAlreadyHoldsIt`.
- The card facts a persona seeds are the provider's own published test card or sample. A card field the provider
  publishes no value for is seeded as `unpublished`.
- The catalogue carries, per persona, the intent, what a tester gets, the provider's own words, the preset names, and
  per instrument the alias, owner, type, card facts, the `providerIds` keys it carries and the minting that produces
  them (`ControlPayloads.PersonaView`, `PersonaInstrumentView`).

Not supported: rules narrowed to the persona's own instrument (give each persona its own run), editing a persona,
customer objects other than Stripe's, and 3-D Secure or Pix personas.
