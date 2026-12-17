# Azericard Fields

Index: [README.md](README.md).

## Shared Fields

Sizes are the vendor's field tables (published rule). Where two tables disagree, both are given. No route carries a
customer identifier; `NAME` is the cardholder's name.

| Field        | Size                           | Published text and notes                                                                                                                                                                                                                                                    |
|--------------|--------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `AMOUNT`     | 1-12                           | "Order total amount in float format with decimal point separator". Examples `10`, `5`, `1.00`, `11.48`. `10.00` and `10.0` sign differently; the simulator echoes the received string.                                                                                    |
| `CURRENCY`   | 03                             | "Order currency: Consist of 3 symbols". Requests use `AZN`; every XML response example returns `<currency>944</currency>` (ISO numeric). Unreconciled.                                                                                                                   |
| `ORDER`      | 6-32; 6-20 in the status table | "Merchant order ID, numeric. Last 6 digits used as a system trace audit number, which must be unique within a day for the terminal id"                                                                                                                                    |
| `DESC`       | 1-50                           |                                                                                                                                                                                                                                                                             |
| `MERCH_NAME` | 1-50                           |                                                                                                                                                                                                                                                                             |
| `MERCH_URL`  | 1-250                          | "Merchant primary web site URL"                                                                                                                                                                                                                                             |
| `BACKREF`    | 1-250                          | "Merchant URL for posting authorization result"                                                                                                                                                                                                                             |
| `TERMINAL`   | 8                              | "Merchant Terminal ID assigned by bank"                                                                                                                                                                                                                                     |
| `EMAIL`      | 80                             | "If this field is present Gateway may send transaction results notification to specified e-mail address". One holding a NUL is answered "Error in e-mail field" (simulator decision: the published text gives no phrase for it).                                         |
| `TRTYPE`     |                                | the operation                                                                                                                                                                                                                                                               |
| `COUNTRY`    | 02                             | only "if merchant system is located in a country other than the gateway server`s country"                                                                                                                                                                                  |
| `MERCH_GMT`  | 1-5                            | "Merchant UTC/GMT time zone offset (e.g. –3)"; required only if the merchant is in another time zone than the gateway; also spelled `MERCHANT_GMT`                                                                                                                         |
| `TIMESTAMP`  | 14                             | "Merchant transaction timestamp **in GMT**: YYYYMMDDHHMMSS. Timestamp difference between merchant server and e-Gateway server **must not exceed 1 hour**, otherwise e-Gateway will reject this transaction." Enforced.                                                    |
| `NONCE`      | 1-64                           | "Must be filled with 8-32 unpredictable random bytes in hexadecimal format. Must be present if MAC is used." Examples are 16 hex characters.                                                                                                                              |
| `LANG`       | 2                              | "Language type"; no value list                                                                                                                                                                                                                                              |
| `NAME`       | 2-45                           | "Customer's name (as indicated on the card)"                                                                                                                                                                                                                                |
| `M_INFO`     | 35000                          | Base64 JSON with `browserScreenHeight`, `browserScreenWidth`, `browserTZ`, `mobilePhone` for 3-D Secure 2. Not in any MAC and not in the callback; the simulator redacts it from the audit, keeps it in no payer session and leaves it out of request fingerprints |
| `P_SIGN`     | 1-256                          | hex, either case                                                                                                                                                                                                                                                            |
| `NOTIFY_URL` |                                | in no field table; posted by the sandbox form `https://testsite.3dsecure.az/sandbox/auth.php` (published example). Purpose unpublished. The simulator accepts it and reads it for nothing                                                                                |

### S2S Card Fields

"2.3 S2S integration", "valid only for merchants with a valid PCI DSS certificate".

| Field               | Size | Published text                                                     |
|---------------------|------|--------------------------------------------------------------------|
| `MERCH_3D_TERM_URL` |      | "MerchantURL where will return Cres response from client ACS."     |
| `CARD`              | 9-19 | "Card number (Primary account number)."                            |
| `EXP`               | 02   | "Card expiration month (Numeric 2 digit value)."                   |
| `EXP_YEAR`          | 02   | "Card expiration year (Numeric 2 digit value: 20XX)"               |
| `CVC2`              | 03   | "Card verification code(last three digits on the signature panel)." |
| `CVC2_RC`           | 01   | `1` present, `0` not provided, `2` illegible                       |

- The simulator never stores, audits, prints or returns `CARD`, `EXP`, `EXP_YEAR` or `CVC2`; it keeps the last four
  digits of the card number.
- `MERCH_3D_TERM_URL` is accepted and not read: no 3-D Secure step is simulated.
- A `CARD` request missing `EXP` or `EXP_YEAR`, carrying a `CVC2_RC` other than `0`, `1` or `2`, or missing `CVC2` when
  `CVC2_RC` is `1` or absent, is answered with the missing-field page naming that field; with `CVC2_RC` `0` or `2` no
  `CVC2` is expected or checked (simulator decision).

### Token and Recurring Fields

"6 Card storage", "7 Recurring". Their use: [stored-cards.md](stored-cards.md).

| Field              | Size | Published text                                                                                                                                                                                         |
|--------------------|------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `TOKEN_ACTION`     | 8    | `REGISTER`: "must be posted when storing the token"; "should not be posted for saved card payments"                                                                                                    |
| `MERCH_TRAN_STATE` | 1    | "Authorization initiation indicator": `S` card storage, `C` CIT payment, `M` MIT unscheduled payment                                                                                                   |
| `MIT_AGREEMENT`    | 1    | "Indicates whether a payment agreement exists with the cardholder for Merchant-Initiated Transactions": `N` MIT Unscheduled, `Y` MIT Scheduled                                                         |
| `MERCH_RN_ID`      | 16   | "Must be generated using 8–32 random bytes and represented in hexadecimal format. Must be considered when MAC is used." Size 16 and 8–32 bytes cannot both hold.                                      |
| `TOKEN`            | 28   | "TOKEN parameter of saved card"                                                                                                                                                                        |
| `EXT_NET_REF`      | 6-32 | "Value returned to the merchant during card storage"; "If the EXT_NET_REF value is not returned in the response to the card storage request, then there is no need to send the parameter during payment" |
| `RECUR_FREQ`       | 2    | "Minimum time interval between authorizations (charges). Numeric format"                                                                                                                               |
| `RECUR_EXP`        | 8    | `YYYYMMDD`; "The subscription may last up to 1 year from the card registration date"                                                                                                                   |

### Response-Only Fields

`ACTION` 1, `RC` 02, `APPROVAL` 06, `RRN` 12, `INT_REF` 1-32 (1-128 in the e-commerce response table), and `CARD`
(masked PAN, in callback examples, in no field table).

## Identifier Spaces

| Identifier | Published                                                                                                                                              | Simulator                                                                                                                                                                       |
|------------|--------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `ORDER`    | numeric, 6-32; the **last 6 digits** must be unique "within a day for the terminal id". Examples `20220628084800`, `20210506070034`, `20230621052514` | uniqueness enforced on `(TERMINAL, day, last 6 digits)`; a collision is answered `ACTION=1`                                                                                     |
| `TERMINAL` | 8, "assigned by bank". Examples `77777777`, `99999999`, `17202191`; one XML example has 7-character `1111111`                                         | neither width enforced; its own bound of 32 characters, refused by `PUT /config` naming `terminalId` (the stored column width, `AzericardTerminal.LONGEST_TERMINAL_THE_STORE_HOLDS`) |
| `RRN`      | 12, ISO-8583 field 37. Examples `112676199769`, `317276406077`, `306276834930`. The `TRTYPE=21/22/24` tables say `1`, a typo                          | 12 digits                                                                                                                                                                       |
| `INT_REF`  | 1-32, "E-Commerce gateway internal reference number". Examples `0A7E21C778330DF2`, `5E3601D7C71745A9`, `4A29E93C607E33DC`                             |                                                                                                                                                                                 |
| `APPROVAL` | 6, ISO-8583 field 38, "**Can be empty if not provided by card management system**". Examples `111111`, `168975`                                       | 6 digits on an approval, empty otherwise                                                                                                                                        |
| `NONCE`    | 1-64 characters carrying 8-32 random bytes                                                                                                             |                                                                                                                                                                                 |
| `TOKEN`    | 28; no charset, no example                                                                                                                             |                                                                                                                                                                                 |
| `P_SIGN`   | 1-256 hex characters; observed 512 (2048-bit RSA, live probe)                                                                                          | the real signature length, never truncated                                                                                                                                      |

Key roles on the [idempotency inspector](../../core/audit-trail.md#idempotency-inspector)
(`AzericardKeyMechanisms.MECHANISMS`): `ORDER` is a duplicate-detection key, its last six digits per terminal per day;
`RRN` and `INT_REF` are correlation keys. There is no true or current-state idempotency key, and no published rule for
a differing payload. `TERMINAL` is not a declared key.
