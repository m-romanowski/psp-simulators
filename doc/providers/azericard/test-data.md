# Test Data

Index: [README.md](README.md).

## Test Cards

"4.1 Test card":

| PAN                | EXP_MONTH | EXP_YEAR | CVV   | SMS OTP |
|--------------------|-----------|----------|-------|---------|
| `4127208104942601` | `05`      | `31`     | `796` | `1111`  |
| `5167513332880780` | `05`      | `31`     | `609` | `1111`  |
| `4127214121630724` | `04`      | `31`     | `536` | `1111`  |

The third is "Tam Card Visa (For ABB Merchants)", on the Azerbaijani page "Tam Card Visa (ABB müştərilərinə)".

No per-card outcome is published. Section 4 says one can "simulate results (approved, declined)" and names no
mechanism. **Simulator decision**, on the [payer page](payer-page.md) and in the
[§2.3 fields](fields.md#s2s-card-fields) alike: the three published cards are authorized through the scenario rules; any
other number, an expiry before the current month of the run's clock, a malformed expiry, or a CVC that is not three
digits (where a CVC is expected, see `CVC2_RC`) is declined `ACTION=2`, `RC=ZZ`. No SMS OTP step is simulated.

## Test Terminals and Keys

- Published test terminals ("4.2 Test terminal"): `17205353`, `17205354` (paired with the ABB card), `17205355`.
- "4.2.1" prints a private key ("must be used to perform test operations"); "4.3 Callback Verification" prints a public
  key ("must be used to verify the authenticity and integrity of the callback"). Both are 2048-bit, `e = 65537`,
  different moduli: **not a pair**. The private key is the merchant's, the public key is the gateway's.
- "MPI" is the gateway itself (host `testmpi.3dsecure.az`; "MPI will send Authorization Response"). Unpublished:
  whether the test public key serves all three terminals, and whether the `MPI Public Key` and `AZERICARDpublic.pem` are
  one file ("9" and "10" still say "File will be provided during the test").

### Live Probes

2026-09-25:

- a `TRTYPE=90` for an unknown `ORDER`, signed with the published private key, is answered `-24` on all three published
  terminals; the same request signed with a local key is answered `-17`. The published key is enrolled on those
  terminals.
- `77777777` (curl samples), `99999999` and `17202191` (the "8.3" example) answer `-17` even under the published key;
  they are illustrative. The "8.3" example's `P_SIGN` is reproduced by neither published key.
- the published public key verifies the `TRTYPE=90` response signature: the recovered block is well-formed PKCS#1 v1.5,
  leading bytes `00 01 ff`, then the SHA-256 DigestInfo prefix `3031300d060960864801650304020105000420`. That it
  verifies a callback is published ("4.3"), not probed.

## Fixtures

`providerIds.token` is required and exactly 28 characters, the `TOKEN` a stored-card payment sends, and becomes a stored
card. A run holds one stored card per `TOKEN`, so a second is `422`. `customerId` and `paymentMethodId` are refused.
Only `type` `card` is accepted. `merchantId` must name a terminal the run configures (`AzericardFixtureCards`).

## Seeded Personas

One persona per intent, each seeding one stored card (`AzericardPersonas`). Core rules:
[Seeded Personas](../../core/fixtures-and-personas.md#seeded-personas), [Fixtures](../../core/fixtures-and-personas.md#fixtures).

| Persona                                                 | Intent                                      | Writes                            |
|---------------------------------------------------------|---------------------------------------------|-----------------------------------|
| `azericard-stored-card-that-succeeds`                   | `a-saved-card-that-succeeds`                | `preauth-success-capture-success` |
| `azericard-stored-card-that-is-declined`                | `a-saved-card-that-is-declined`             | `preauth-success-capture-decline` |
| `azericard-stored-card-whose-completion-answer-is-lost` | `a-saved-card-whose-capture-answer-is-lost` | `capture-accepted-response-lost`  |

| What it seeds          | Value                                                                                                                                                                                                                                     |
|------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `alias`                | the persona's own name                                                                                                                                                                                                                    |
| `ownerId`              | `a-cardholder-azericard-holds-a-token-for` (`AzericardPersonas.THE_OWNER`)                                                                                                                                                                |
| `type`                 | `card`                                                                                                                                                                                                                                    |
| `providerIds.token`    | minted by `AzericardStoredCard.aToken`, the same minting a card-storing authorization uses: 28 uppercase hexadecimal characters, no prefix, the width a stored-card payment sends under `TOKEN` (`AzericardPersonas.HOW_A_TOKEN_IS_MINTED`) |
| `last4`                | `2601`, from the first [published test card](#test-cards), whose `EXP_MONTH` and `EXP_YEAR` are `05` and `31`                                                                                                                             |
| `expMonth` / `expYear` | `5` / `2031`                                                                                                                                                                                                                              |
| `brand`, `funding`     | `unpublished`: the published table carries a PAN, an expiry, a CVV and an SMS OTP, and names a brand for one other row only                                                                                                               |

- Seed it into an account this run configures for Azericard: a stored card belongs to the `TERMINAL` that stored it,
  and a card with no terminal could never be charged (`AzericardPersonas.AN_INSTRUMENT_BELONGS_TO_A_TERMINAL`).
- Each persona mints a `TOKEN` of its own, so seeding one does not claim the id another needs.
