# Azericard P_SIGN Signing

How requests, responses and callbacks are signed. Index: [README.md](README.md).

## Authentication, Signing and Transport

- Requests are HTTP `POST`, `application/x-www-form-urlencoded` (published rule and every curl sample).
- `P_SIGN`: "`P_SIGN | 1-256 | Merchant MAC in hexadecimal form.`" (published rule).
- MAC source: "all field values from the format tables are prefixed with the decimal field length in ASCII and
  concatenated in a specified order" (published rule, "P-Sign generation").
- An absent or empty value contributes a bare `-` and **no length prefix**: "If the field is not present, the '-'
  character is added to the message in its place", and "if the value of any of the specified variables is sent empty,
  then a - (hyphen) sign is added instead of that value, **and its length is ignored in the P_SIGN part**" (published
  rule, "Calculation of callback P_SIGN"). The `ACTION=3` example returns `APPROVAL`, `RRN` and `INT_REF` all empty, so
  this is on the ordinary callback path.
- `P_SIGN` is never in its own source: "MAC is calculated over all fields ... except the MAC field ("P_SIGN") itself".
- Algorithm: "The default MAC algorithm is RSAwithSHA256. Additional options may be available on demand", and the
  administrator "may specify which algorithm will be used for a particular merchant terminal" (published rule).
- Key length floor: "at least 112 bits for asymmetric cryptographic algorithms and 2048 bits for RSA with SHA256".
- Hex case: "MAC field value can be either an upper case or lower case hexadecimal string". The simulator emits upper
  case, as the sandbox does (live probe, `TRTYPE=90`: `"signature":"5EC7B40839EB09DE..."`), and accepts either.
- Key generation is published only as `openssl genrsa -out merchant_name_private_key.pem 2048` and
  `openssl rsa -in merchant_name_private_key.pem -pubout -out merchant_name_public_key.pem`. The simulator accepts PKCS#1
  and PKCS#8 private keys and X.509 SubjectPublicKeyInfo public keys.
- Key directions: "merchant should generate and give his public key to Azericard and Azericard will give his public key
  to merchant". The merchant verifies gateway messages: "use the `hex2bin(P_SIGN)` function, then verify the data via
  `AZERICARDpublic.pem`". The account settings that hold the keys are in [README.md](README.md#account-settings).
- Completion and reversal "may be mutually authenticated with SSL client/server certificates and does not require MAC,
  if they are not mutually authenticated, MAC for these messages is mandatory" (published rule). **Simulator decision:**
  the MAC is always required on `TRTYPE=21/22/24`; mutual TLS is not implemented.

## Signature Field Order

Four orders are published. Each worked example below was reproduced byte for byte with Azericard's own calculator
(published example plus live probe of the vendor tool).

| Operation                                   | Fields, in order                                                                                                                                                                                                                                                                                                  | Sent but not in the MAC                                                   |
|---------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|
| `TRTYPE=0`, `TRTYPE=1` ("2.2.1")            | `AMOUNT`, `CURRENCY`, `TERMINAL`, `TRTYPE`, `TIMESTAMP`, `NONCE`, `MERCH_URL`                                                                                                                                                                                                                                     | `ORDER`, `DESC`, `MERCH_NAME`, `EMAIL`, `COUNTRY`, `MERCH_GMT`, `BACKREF` |
| `TRTYPE=21/22/24` ("2.2.2"–"2.2.4")         | published: `AMOUNT`, `CURRENCY`, `TERMINAL`, `TRTYPE`, `ORDER`, `RRN`, `INT_REF`; live probe, 2026-10-12, against the gateway a real merchant reaches: `AMOUNT`, `CURRENCY`, `ORDER`, `RRN`, `INT_REF`, `TERMINAL`, `TRTYPE`, `TIMESTAMP`, `NONCE`. `azericard.settlement-mac` names which of the two a terminal is verified against, `LIVE_WIRE` by default | published: `TIMESTAMP`, `NONCE`; live probe: none                         |
| `TRTYPE=90` ("8.3")                         | `ORDER`, `TERMINAL`, `TRTYPE`, `TIMESTAMP`, `NONCE`                                                                                                                                                                                                                                                               | `TRAN_TRTYPE`                                                             |
| Callback ("Calculation of callback P_SIGN") | `AMOUNT`, `TERMINAL`, `APPROVAL`, `RRN`, `INT_REF`                                                                                                                                                                                                                                                                | —                                                                         |

Worked examples:

- `TRTYPE=1`: `11.48`, `USD`, `99999999`, `1`, `20030105153021`, `F2B2DD7E603A7ADA`, `www.sample.com` →
  `511.483USD89999999911142003010515302116F2B2DD7E603A7ADA14www.sample.com`.
- `TRTYPE=21`: `11.48`, `USD`, `99999999`, `21`, `20210506070034`, `112676199769`, `5E3601D7C71745A9` →
  `511.483USD899999999221142021050607003412112676199769165E3601D7C71745A9`. This is the published order, computed for a
  terminal whose `azericard.settlement-mac` is `PUBLISHED_EXAMPLE`. The default signs the live-probe order, which the
  manual's example cannot be checked against because it names no `TIMESTAMP` and no `NONCE`.
- `TRTYPE=90`: `20211112075614`, `17202191`, `90`, `20211112075714`, `7cfb4c2512eeec72` →
  `14202111120756148172021912901420211112075714167cfb4c2512eeec72`. The manual captions this 62-character string "This
  string is 190 bytes long"; the string is the contract.
- Callback: `11.48`, `99999999`, `168975`, `306276834930`, `4A29E93C607E33DC` →
  `511.48899999999616897512306276834930164A29E93C607E33DC`.

Traps:

- The completion/reversal order is **not** the "Order description" request-field table of "2.1.1"; signing that table's
  order produces a MAC the gateway rejects.
- "2.2" also shows a source string `81720078010511.48142003010515302116IT Books. Qty: 2` (`TERMINAL`, `TRTYPE`, `AMOUNT`,
  `TIMESTAMP`, `DESC`) that matches no published order. It is not implemented.
- "2.2" prefaces the orders with "The order of fields **in test terminal** (terminal id: The terminal will be presented
  during the test) is as follows", so strictly they describe the test terminal, while section 4 publishes test terminals
  (unresolved). The simulator treats the orders as the contract; the order is not configurable.

### Unpublished Orders

No MAC calculator is published for the token endpoint.

| Operation                                                  | Simulator decision                                                                                              | Evidence                                                                                                                                  |
|------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------|
| MIT stored-card payment, `/token/cgi_link`                 | the `TRTYPE=0/1` order; no token field signed                                                                   | live probe, 2026-09-25 and 2026-09-29: `AMOUNT`, `CURRENCY`, `TERMINAL`, `TRTYPE`, `TIMESTAMP`, `NONCE`, `MERCH_URL`                      |
| card registration (`MERCH_TRAN_STATE=S`)                   | the same order; `TOKEN_ACTION`, `MERCH_TRAN_STATE`, `MERCH_RN_ID`, `MIT_AGREEMENT` unsigned                      | live probe, 2026-09-29, the same seven fields                                                                                             |
| CIT payment, `TRTYPE=0` on the token route                 | same order, `TOKEN_ACTION`, `MERCH_TRAN_STATE`, `MERCH_RN_ID`, `MIT_AGREEMENT`, `TOKEN`, `EXT_NET_REF` unsigned | nothing published; "6" and "7" are additive to the e-commerce request, but `MERCH_RN_ID` is glossed "Must be considered when MAC is used" |
| synchronous response `P_SIGN` (`cgi_link` and `TRTYPE=90`) | the five-field callback order                                                                                   | published for the callback only                                                                                                           |
