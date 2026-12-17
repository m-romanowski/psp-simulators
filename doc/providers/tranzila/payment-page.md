# Tranzila Payment Page (DirectNG)

`GET` or `POST /tranzila/directng/{terminal}/iframenew.php`; POST "strongly recommend[ed]", key-value pairs (published
rule, "Data Transfer Methods"). The page itself is a simulator decision: Tranzila publishes its parameters and its
return, not its form. Every refusal of a parameter is a page of the simulator's own words
([Error Shape](status-and-errors.md#error-shape)) and opens nothing. The payer routes and how they are recorded:
[Hosts and Paths](transport.md#hosts-and-paths).

## Parameters

| Parameter                                         | Published                                                                             | Simulator                                                   |
|---------------------------------------------------|---------------------------------------------------------------------------------------|-------------------------------------------------------------|
| `sum`                                             | "Positive Decimal Number"                                                             | required; digits with an optional fraction, above zero      |
| `currency`                                        | `1` NIS, `2` USD, `978` Euro, `826` GBP                                               | required                                                    |
| `tranmode`                                        | `A` standard, `V` J5, `K` token without checking card, `N` J2, `J` standing order; legacy adds "With token add K (AK, NK, VK)" | required (the table marks it so); `A`, `V`, `N`, `K`, `AK`, `VK`, `NK`; `J` refused |
| `cred_type`                                       | `1`, `6`, `8`                                                                         | `1` only                                                    |
| `success_url_address`, `fail_url_address`, `notify_url_address` | URLs                                                                   | absolute `http` or `https` addresses; `notify_url_address` must be a callback target configured for the terminal's account, or no page is opened (simulator decision: the simulator only calls addresses an account configured) |
| `DCdisable`                                       | ≤254 characters                                                                       | [Duplicates and DCdisable](duplicates-and-handshake.md#duplicates-and-dcdisable) |
| `thtk`                                            | the Handshake token                                                                   | [Handshake V2](duplicates-and-handshake.md#handshake-v2)    |
| `myid`, `company`, `contact`, `email`, `phone`, `address`, `city`, `pdesc`, `remarks`, `json_purchase_data` | predetermined fields          | echoed in the return like every other parameter             |
| any other parameter, a shop's own `orderid` among them | "the parameters entered on the payment page" come back ("Data Retrieval") | echoed in the return and the notify, in the order received |
| `apple_pay`, `google_pay`                         | `1` "Add the option to pay with Apple Pay" / "with Google" ("Add Digital wallets Payment Options") | `1` offers the wallet's stand-in button ([Apple Pay and Google Pay](#apple-pay-and-google-pay)); echoed like every other parameter |
| `bit_pay`, `ppnewwin`, `recur_*`, display parameters | published                                                                          | ignored                                                     |

`myid` is the payer's national ID, the page's counterpart of the API's `card_holder_id`: it travels to the shop in the
return and the notify and is withheld from every trail row ([Withheld from the Trail](README.md#withheld-from-the-trail)). It is kept
with the page, with every other parameter to echo, so that a notify can be sent again, and is forgotten when the test
run is reset.

## Payer Actions

| What the payer does                     | Simulator                                                                                                  |
|-----------------------------------------|------------------------------------------------------------------------------------------------------------|
| picks a card                            | by alias, from `published-9022`, a Visa ending `9022` standing for the published test card `4907639999909022` (its token takes that card's frictionless success in an API 3-D Secure debit), and every payment-method fixture of the run that carries a token; the page asks for no card number, CVV or ID |
| pays under `A`, `V`, `N`, `AK`, `VK`, `NK` | the same transaction an API `debit`, `verify` `5` or `verify` `2` makes, with the card's token as `card_number`, the page's `DCdisable` and the run's scenario rules; a card charged on the page is kept as its last four digits only |
| pays under `K`                          | no transaction; `Response` per `tranzila.verification-approval-code` and the card's token as `TranzilaTK`; no scenario rule applies |
| pays under a `DCdisable` already approved | no transaction, no return and no notify; the page shows "This payment has already been paid. Please contact customer service." and stays open |
| leaves                                  | the page ends with no transaction, no return and no notify (no cancel return is published)                 |

- `published-9022` is the page's own, and its token is not one the card API knows by itself: it charges on the card API
  of a run once a page of that run returned it as `TranzilaTK`, whether a transaction carries it or a `K` page saved
  it, and answers `20111` in any other run.
- The published test card answers by the scenario like any other card here: the page performs no 3-D Secure.

## Apple Pay and Google Pay

"the response to an APPLE transaction is the regular response to a credit card transaction" (published rule,
DirectNG): a wallet payment is a card payment of the page's tranmode. A real wallet sheet needs Apple's or Google's
own script and device, so the page shows a stand-in button per wallet and a sheet of this simulator's own (simulator
decision).

| What the payer does                         | Simulator                                                                                                  |
|---------------------------------------------|------------------------------------------------------------------------------------------------------------|
| opens a page with `apple_pay=1` / `google_pay=1` under `A`, `V`, `AK` or `VK` | a button per wallet beside the card form, `GET` to `/tranzila/directng/{terminal}/payer/{pageId}/wallet/apple_pay` or `.../google_pay` |
| opens a page with a wallet under `N`, `NK` or `K` | no button: the page offers the card form only (simulator decision: no refusal is published, and a hidden option still lets the payer pay by card, as a page without the wallet does) |
| taps a wallet button                        | the sheet: the amount, the run's cards (`published-9022` and the fixtures) as the card in the wallet, a confirm button that posts `wallet`, `card` and `outcome=PAID` to the payer's submission, and a cancel back to the waiting page; no script, the page's own policy |
| confirms                                    | the transaction an API `debit` or `verify` `5` makes for that card, under the run's scenario rules, the page's `DCdisable` and its `thtk`, with the transaction's `broker` the wallet's; browser return and notify exactly as for a card |
| names a wallet the page does not offer, or one not served | `422` on the submission and on the sheet of a wallet not offered, `404` on the sheet of a wallet not served; the page stays open |

- The return and the notify carry the published fields only; no wallet field is published for them, so a wallet
  payment is told apart by the lookups' `broker`.
- `ccno` and the lookups show the picked card's last four. Published: "The last 4 digits shown are the Device
  Account Number, not the actual card number" (Apple Pay page); simulator decision: the stand-in has no device
  account, so the picked card stands for it.
- `TranzilaTK` is a token minted for the payment, never the picked fixture's own (simulator decision: the wallet
  hands Tranzila a card the shop never held, so a token the shop already holds would be a different card).
- A scenario rule matches a wallet payment as the card payment it is, by operation (`debit`, `verify`), amount and
  the picked card's token; no `wallet` fact is added, since the processor sees a card payment (published rule above).
- The Hosted Fields wallet charges are out of scope ([Out of Scope](README.md#out-of-scope)).

### Wallet Tokens

Decisions on contradictory text ([Vendor Contradictions](vendor-contradictions.md)):

- A token's wallet is the wallet that paid the original transaction the token was minted for; a follow-on carrying the
  token, or carrying another token, never changes it.
- A card's own token (the published card's or a fixture's) may `credit`, `force` or `cancel` a wallet payment of the
  same card (simulator decision: the stand-in's card is the card the payer picked, and the only published refusal is
  of a different card), and stays a card token afterwards.

| Token          | Simulator on the card API                                                                                   |
|----------------|-------------------------------------------------------------------------------------------------------------|
| Google Pay     | a token like any other: `force`, `credit`, `cancel`, `reversal`, and a new `debit` or `verify`, which records no `broker` ("Google Pay transactions create a Tranzila token for future use", DirectNG) |
| Apple Pay      | `force` (J5 then J4 by API, Apple Pay page), `credit` and `cancel` of its own payment; a new `debit` or `verify` is refused `20111` ("cannot be used for new recurring payments", Apple Pay page; simulator decision: the API has no field telling a recurring charge from another charge on a token, so every new charge is refused, with the published token-check code) |
| Apple Pay, another payment | a `force` or `credit` of a payment other than the one it paid is refused `20112` (simulator decision: the token stands for a device account only its own payment charged, and `20112`'s text names a credit to "a different card than the one originally charged") |

## Browser Return and Notify

"the payment page will redirect to either the success or failure URL … The transaction data is returned as an array
through POST or GET" (published rule). "If a Notify page is configured, the transaction data will also be sent to it
simultaneously." Published return (published example, "Response Structure"):

```
supplier, sum, currency, Response=000, company, contact, email, phone, fax, address, city, zip, pdesc, lang,
transaction_id=41044, index=41044, ccno=4207, transaction_source=1, Responsecv=0, Responseid=1,
cardtype=1, cardissuer=1, cardacquirer=2, TranzilaTK, txn_type=debit, tranmode=A, club_number=088
```

| Rule                                                                                                   | Evidence                          | Simulator                                                                  |
|--------------------------------------------------------------------------------------------------------|-----------------------------------|----------------------------------------------------------------------------|
| return method is a terminal setting ("Return Method"); guides set POST                                 | published rule                    | a `POST` form to `success_url_address` (approved) or `fail_url_address` (declined), submitted by one inline script the page's policy admits by its hash; with no address for the outcome, the page shows the fields itself, `TranzilaTK` withheld |
| `Response` `000` = success; `ccno` last 4; `TranzilaTK` "if tokenization is enabled"                   | published rule                    | `TranzilaTK` on every approved attempt; J2, J5 and `K` `Response` per `tranzila.verification-approval-code` (for `K`, inference from the `777` text) |
| `cardissuer`, `cardacquirer`                                                                           | published tables ("Key Response Fields") | simulator decision: `cardissuer` `1` for every card, as the one published sample has it (`cardtype=1`, `cardissuer=1`, `cardacquirer=2`); `cardacquirer` by card type from the published table, `1` Isracard, `3` Diners, `4` Amex and `2` (Visa Cal) for every other |
| `Responsecv`, `Responseid`                                                                             | published example                 | `0`: the page collects neither                                             |
| fields returned                                                                                        | published example; "Data Retrieval": "the response from the credit card companies, along with the parameters entered on the payment page" (published rule) | `supplier`, `sum`, `currency` as sent, `Response`, every other parameter the page received but `thtk` and the names the return sets itself, `transaction_id` and `index` (none for `K`), `ccno`, `Responsecv`, `Responseid`, `cardtype`, `cardissuer`, `cardacquirer`, `TranzilaTK`, `txn_type` (none for `K`), `tranmode` as sent, then the handshake's `request_params`; the return's own value wins a name both carry |
| notify: `application/x-www-form-urlencoded` `POST`                                                     | published rule (notify guides)    | as published                                                               |
| notify fields: `ConfirmationCode?: string; // Success confirmation` among them                          | published example (Lovable notify guide) | simulator decision: the return's fields plus `ConfirmationCode`, the transaction's auth number, when it has one |
| notify address: `notify_url_address`, "Or add through tranzila settings"                              | published rule                    | `notify_url_address`; without one, the account's one configured callback target stands for the terminal's setting, and with none or several no notify is sent |
| notify acknowledged by `Return "OK" with status 200 (otherwise Tranzila retries).`                      | published rule (Base44 guide)     | `200` with body `OK` acknowledges; anything else is retried                |
| notify signature                                                                                       | none published                    | unsigned                                                                   |
| notify retry schedule; notify on a declined attempt                                                    | unpublished                       | `simulator.webhook.retry-delays` ([Account Settings](README.md#account-settings)); sent for every finished attempt, approved or declined |

`Responsecv` (one `v`) is the page's spelling; the API answers `Responsecvv`.
