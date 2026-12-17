# Screen Rules

Rules every `/ui` screen follows. Payer addresses have their own file, [`payer-addresses.md`](payer-addresses.md).

## UI Principles

- The first screen is a dashboard, not a landing page.
- Screens are built for scanning, filtering and fast operation. Dense tables are preferred for audit and state.
- Every state-changing action is explicit and needs a `confirm`.
- Nothing is hidden: scenarios, provider state and scheduled actions are all visible.
- Provider-native terms and normalized terms appear side by side.
- The screens work on desktop and tablet. Mobile is secondary.
- For any audited request, the UI shows which scenario matched and why.

## Coverage and Credentials

- The UI covers what the API covers and no more. A screen action exists only where a call already does.
- No screen asks for a credential. Where a request would be signed with a key the simulator does not hold, the screen
  says the payment does not travel the signed wire.
- A screen action skips the provider's credential and signature checks, so it cannot exercise a credential failure.
- A `match.header` rule never fires from a screen. The screen lists the run's header rules.
- A card is shown as brand, last four digits, expiry and alias, never as a number.
- A screen finishes a hosted page by the id it printed and never prints a working payer address
  ([`payer-addresses.md`](payer-addresses.md)).
- A payer page a provider hands out (Grow's `/far`, Worldline's `hostedTokenizationUrl`) is a provider route, not a
  screen, and none of these rules apply to it: it is built for a phone, may be framed, and takes a card by alias.

## Actions and the Trail

- A capture or refund must name an amount. A cancel takes none. An action that no longer applies is not offered.
- A screen action writes one `UI` trail row and no provider exchange rows. An action the provider refused writes
  nothing. An action a scenario rule refused writes one row that names the rule.
- Every screen a form may come back to judges what the bar carries and prints the refusal on itself. That includes the
  checks screen, although its checks name no tester's run, because the bar hands its provider and run to whatever screen
  is clicked next (`SmokeScreen.theRefusalThisScreenPrints`). The sweep over those screens requires a refusal from each.

## Form Fields

Fields of the payment wizard, the Look a payment up screen and the account form. The provider is the only validator: no
control in this UI judges a value the provider will judge.

### Who Consumes the Value Decides the Control

Applies to the payment wizard and the Look a payment up screen alike.

- **A value the provider reads is a box** a tester types anything into. Values the provider declares, or values this
  test run has already produced, are suggested on the box as a `<datalist>` and printed beside it, each under the
  sentence whoever offered it wrote.
- An offering states what is on offer, never what may be sent. Nothing between the box and the provider judges what was
  typed, so every refusal the provider publishes is reachable by clicking: Stripe refuses an unpublished `confirm` and
  `usage`, Worldline an unpublished `authorizationMode`, Autra an unpublished `transactionType`, each in its own words.
  Grow refuses no `paymentType` and reads none of it, so a wizard refusing one would invent a refusal Grow does not have.
- A run-produced value is forwarded to the provider too, so it is a box as well. Grow answers `err.id 140` for a
  `cardToken` that business never saved, Autra `400 INVALID_PAYMENT_ID` and `404 PAYMENT_NOT_FOUND` for a `paymentId` it
  holds no payment under. The three fields drawn that way (`GrowOrigination`, `GrowReads`, `AutraReads`) reach those
  refusals by typing.
- **A callback target is the one list.** This simulator posts the callback, so it reads that address and refuses one
  this run does not configure (`OriginationControl`, whose refusal says so;
  `AFieldATesterFillsIn.thisSimulatorIsTheOneThatConsumesTheValue`, which both screens ask).
- A read declares no callback target (`DeclaredRead` refuses one, because a read posts nothing), so the Look a payment
  up screen draws no list for any field and the two ports render one way. `ReadPageTest` holds that, for a run-produced
  value and for a vocabulary a provider publishes.
- No read declares a vocabulary. Autra declares its `status` and `type` as boxes with the accepted values in the
  sentence beside each: a status is a comma-separated list of two, and a list of single values could send neither that
  nor the unpublished value `400 INVALID_STATUS` and `400 INVALID_TYPE` are reached with. A read that did declare one
  would be drawn as a box with its values suggested, as the wizard draws one.
- Any other field the provider declares no values for stays a box: a credential and a code the provider publishes as a
  grammar are free text by nature.
- `GET /__simulator/{provider}/config/fields` publishes the same declaration for a client with no screen. The
  configuration call still refuses a value no field accepts.

### Spans of Time

- A field the provider declares as a span is a number beside a unit (seconds, minutes, hours, days), opening on the unit
  the provider's own example is counted in. The clock's advance box is the same control, opening on hours.
- `ui/ADurationInWords.java` composes the two into the ISO-8601 duration the column and the control API hold, and reads
  a span back as the largest unit that counts it without a remainder. That is exact in both directions: a span the form
  states and sends again is the string it was handed.
- The span control validates nothing: no `min`, `max`, `step`, `pattern` or `required`, and no `type="number"`. The
  provider judges whatever it composes, and a value it cannot count travels on as written, so every refusal
  `StripeCaptureWindow`, `StripeWebhookSigning`, `GrowHoldWindow` and `ClockAdvance` report of a span is reachable by
  clicking.
- One measured exception: `inputmode="numeric"` raises a digits-only keypad on a phone, where a minus sign cannot be
  typed, so the negative span a provider refuses is reachable from a desk and not from a phone keyboard. The attribute
  hints a keyboard and constrains nothing; a value of any shape pasted into the box is sent as pasted.

### No Browser Validation

`verifyNoBrowserValidation` fails the build on:

- any control of this UI carrying `min`, `max`, `step`, `pattern`, `required` or `type="number"`, reading whole elements
  over every template, provider-contributed ones included;
- any source under `kernel` or `ui` that asks a field whether a provider publishes the value a tester typed. The core
  reads no declared list at all, and a screen reads one only to offer it.

The demo shop's templates are outside it: that application is a merchant's, where a required field is the merchant's
business and no provider of this simulator is the validator.

### Printing a Stored Value

Where a screen prints a stored field, the words lead and the stored value stays beside them. That order holds for every
value a screen reads back: the words are what a tester came for, the value is their only bridge to the control API. The
field's own explanation and the provider's refusals name both forms, because one sentence is read by a tester and by
whoever writes the value into a call.

### Account Form Hints

- Every box hints a worked example of a value its provider accepts, never the key the provider reads it under.
  `ProviderAccountFields` refuses a declaration whose box carries no example, because the only other hint would be that
  key, a developer's name for the field. `ProviderAccountFieldsIntegrationTest` configures an account of each provider
  from the hints its own boxes show.
- A field offered as a list hints nothing, having no box drawn for it.
- A value that is a whole block of many lines is `FieldShape.A_BLOCK_OF_MANY_LINES`, drawn as a `<textarea>` so a tester
  can paste the block, and hints the line the block begins with. Azericard's two PEM boxes are the only ones, a 2048-bit
  key being too long for any hint. The sentence beside each names the shape its reader takes
  (`AzericardKeys.PUBLIC_KEY_SHAPE`, `PRIVATE_KEY_SHAPE`) and the `openssl` commands Azericard publishes for writing a
  pair. The hint alone is refused as a key, which is what makes it a shape and not a value.

## Refusals

### Naming the Box

A refusal printed on the account screen names the box as it is labelled: `terminal id is required by provider
azericard, ...` where the property is `accounts[0].configuration.terminalId`. The property is the right name for a
field of a request body, so the control API answer and the trail row's `refusedBecause` keep it verbatim.
`AccountForm.View.theRefusalAsTheBoxesOnThisScreenAreNamed` rewrites the leading property of the screen's copy alone,
from the labels of the boxes the form draws, and leaves a refusal naming no box as it stands.

### A Shape Said in Words

A refusal of a value outside a published shape names the pattern, then says the shape in words, so a suite author
matching on the pattern and a tester reading it beside a box are both answered:

`testRunId must match [A-Za-z0-9][A-Za-z0-9._-]{0,63}, which is at most 64 characters, the first a letter or a digit
and the rest a letter, a digit, a dot, a hyphen or an underscore, for example checkout-smoke`

- `AShapeSaidInWords` reads the length, the characters and the first character off the pattern by measuring it, so the
  words cannot drift from what is enforced. Every character of a kind is tried before that kind is named. Every length
  up to one past the counts the pattern writes is tried before a longest is stated or left unstated. A worked example
  the pattern does not accept is refused.
- Said this way: `TestRunId`, `ProviderId`, `DeclaredPersona`, `simulator.default-test-run-id` and Autra's `documentId`.
- A bound a box enforces beside its pattern is invisible to the words, so it is written into the pattern: Autra's
  `documentId` is `[0-9]{1,32}`, the width its store holds.
- A clause of whoever published a shape is composed into the measured words before the worked example
  (`AShapeSaidInWords.theRefusalOf(name, clause)`, `DeclaredPersona`), where it qualifies the pattern, not the example.

A shape `AShapeSaidInWords` cannot state is refused at construction rather than stated wrongly, and belongs to whoever
published it:

| Refused shape                                   | Example                                                                     |
|-------------------------------------------------|-----------------------------------------------------------------------------|
| a grammar                                       | Autra's `[0-9]{2} - .+`                                                     |
| a sign outside the character set                | Azericard's `-?[0-9A-Za-z]{1,2}` (the core does state its code part `[0-9A-Za-z]{1,2}`) |
| a set admitting a character the core has no word for | Worldline's `[^/?#]+`                                                  |
| a class admitting part of a kind                | `[0-5]{4}`                                                                  |
| a run of lengths with a gap in it               |                                                                             |
| counts multiplying past 512                     |                                                                             |

The provider shapes above each carry the provider's own sentence beside the pattern, pinned by a test of the values that
sentence names. A provider composing around the measured words says what the measured count covers, so it is not read
as the width of the whole box. Azericard's reads `a response code of at most 2 characters, each a letter or a digit,
optionally signed with a leading hyphen that count does not include`, and its vendor evidence follows in a sentence of
its own.
