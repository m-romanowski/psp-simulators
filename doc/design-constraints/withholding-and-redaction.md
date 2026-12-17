# Withholding, Redaction and Diagnostics

What a diagnostic may say, what the trail keeps of an answer or a delivery, and what a screen shows of it. The gate
named throughout is `verifyEveryProviderWithholdsWhatItAnswers`, which reads the compiled classes. Keyed-exchange
bodies are withheld the same way: [idempotency.md](idempotency.md#body).

## A diagnostic names the field, never the value

- Validation errors, log lines and messages name the property path, the field or the rule. They never include the
  value. This applies to configuration validation, request binding, signature verification and audit rendering.
- Spring's `Errors.rejectValue` keeps the value (`rejected value [...]`), so configuration validation uses
  `Errors.reject` with the path in the message.
- The rule covers diagnostics, not form state. An input field may show back what its reader typed.
- A redacted entry keeps its key, and one fixed-length marker per value sent. Key matching ignores case.
- Reasons: a redacted value is redacted the same way wherever that happens, secrets arrive as values that something
  validates, and the configuration surface carries credentials (`doc/ui/technical-ui-requirements.md`, "Security
  Model", "Non-Functional Requirements", `doc/core/README.md`, "Common Simulator Control API").
- Withholding a secret is the other answer, not a lapse in that consistency. A run bundle carries no secret and names the
  field it left out in `PortableAccount.secretsItDoesNotCarry`, so there is nothing in it to redact
  (`doc/ui/technical-ui-requirements.md`, "Non-Functional Requirements").

## A screen withholds, it does not redact

Redaction happens on write, and reads return what was stored. A screen never redacts again and never reverses a
redaction. It decides only what is visible, and applies that uniformly. A field's name and how many times it was sent
are always shown. Its value is shown only in the one record that was opened, and only when asked for by name. The trail
keeps `pageField[...]` personal data in clear.

## Response declarations

Every provider declares what its answers are withheld under, and the address of its payer page is the floor.

- Each provider module declares `SENSITIVE_RESPONSE_FIELDS` in one class of its own package. Every class of that module
  which writes an `OUTBOUND_RESPONSE` row reads that declaration. A provider added with no declaration, or with a class
  that answers around it, fails the build.
- A row is read as carrying the `AuditDirection` named where it is built and in the methods of its own class that reach
  that builder. A row-building method whose direction no reaching method names fails the build, because the gate could
  read no direction for it and its class would drop out of the set the gate examines.
- A module's declaration is read from what one of its own classes stores into its own field of that name. A store into
  another class's field declares nothing, and a class storing into its own declaration twice is refused.

### The gate reads the read, not the reach

Whether the body a class hands the trail is one the declaration's keys could match is a fact about that one site, which
the unit test of each row states. The gate states only that every answering class reads the module's own declaration.

| Site                                                 | Can the declaration match?                                                              |
|------------------------------------------------------|-----------------------------------------------------------------------------------------|
| grow's payer page                                    | no: its row is keyed `normalizedStatus`, while every declared grow key is under `data.` |
| both of azericard's answering classes                | no: azericard declares no key                                                           |
| autra's card page, worldline's tokenization checkout | no: each hands the trail an empty body                                                  |
| each of tranzila's answering classes                 | yes                                                                                     |

### Response key matching

The comparison follows each module's own redactor, read for each declaration separately, because one module hands its
two declarations to different redactors.

- `Redaction.redact` matches a whole key. For autra, azericard, grow, tranzila and worldline a published name is met by a
  declared key equal to it, or by a declared path ending in it. That is how grow's `data.url` covers the `url` its
  flattened body is keyed under, and why a bracketed key would not.
- Stripe's own `withholding` reads the last segment of every key, so stripe's responses are compared that way.
- The key a name is finally published under is composed at run time and is invisible to the gate. A declaration that
  can no longer match the body beside it is caught by the unit test that reads the row, never by the gate.

### The payer page address floor

- The floor is the address of the payer page the provider declares as `ThePayerStep.APageThisSimulatorServes`. For grow
  and autra it carries the one-time token a payer completes a payment with (azericard's and worldline's do not).
- A published name whose own words include `url`, `uri`, `link`, `href` or `location` is either withheld or registered
  in `TrailWithholdingConvention.THE_ADDRESSES_A_MODULE_MAY_ANSWER_IN_THE_CLEAR` against the one provider that publishes
  it, with the reason that address is no secret of that provider. The registration is the decision; the gate reports
  only that nobody made it.
- The floor covers addresses only. A name reading as a token or a secret names an account setting, an environment
  variable, a persona or a database column across the provider modules far more often than a field an answer carries,
  so a floor over those words would be a guess with a registry larger than the rule.
- Azericard withholds nothing and is registered in `TrailWithholdingConvention.THE_PAGES_WHOSE_ADDRESS_NOTHING_ANSWERS`:
  a payer reaches its page because the merchant posts their browser to the gateway address it configured, so azericard
  answers no address for it, and what a merchant may not forge is the `P_SIGN` it computes.
- Worldline publishes the same page address twice, as `hostedTokenizationUrl` and as the deprecated-but-populated
  `partialRedirectUrl`, and withholds both. The page asks for no token and is reached by `hostedTokenizationId` alone,
  which the same trail row keeps as the object it names. So for worldline the floor holds the module to withholding
  every field that carries the address, not to the address being secret.
- No payer page address reaches the object screen either, which prints `relatedObjects` verbatim:
  `verifyNoPayerUrlAmongRelatedObjects` holds every module to that. `WorldlineProvider.relatedObjectsOfSession` names
  the merchant, the deadline and the card a payer stored.
- Response headers are outside this mechanism: the declaration is applied to the body a module hands the trail, and a
  row's headers are what the delivery carried. Worldline's rows keep its `Location`, naming the created payment's own
  resource. Grow's payer page rows keep no header at all.

## Delivery declarations

Every provider declares what its deliveries are withheld under, and composing a body is what owes a declaration.

- The body delivered to a tester's endpoint is kept as a trail row under `OUTBOUND_WEBHOOK_ATTEMPT`,
  `OUTBOUND_WEBHOOK_DROPPED` or `OUTBOUND_WEBHOOK_NOT_SENT`. Every such row is written from `WebhookPayload.sanitizedBody`,
  never from the wire bytes, so a tester reads the withheld body the provider handed over.
- That is read of each method that writes such a row, and of the methods of its own class which reach it, at the same
  granularity as a row's direction, so one writer in a class reading the withheld body admits no other writer in it.
- Each module that mints such a body declares `SENSITIVE_DELIVERY_FIELDS` in one class of its own package, and every
  class of it that composes one reads that declaration. The gate reads both.
- A minting class is found by its construction of `WebhookPayload`, not by a row's direction: the kernel keeps the row,
  so no provider class names a delivery direction.
- A class that mints a payload out of a body another class already withheld, by reading it back through
  `sanitizedBody`, composes no field and is held to no declaration. `StripeWebhookRendering`, which re-signs the event
  stripe's scheduling class already withheld, is the one such class.
- Composing, not minting, obliges a module to withhold a field or register that it has none, because a module that
  composes nothing would be registering a decision about fields it writes none of.

| Module    | Delivery declaration                                                                                                           |
|-----------|--------------------------------------------------------------------------------------------------------------------------------|
| Grow      | `data[processToken]`, `data[transactionToken]`, `data[cardToken]`, `data[customFields][cField1]`                               |
| Stripe    | `data.object.client_secret`                                                                                                    |
| Tranzila  | `TranzilaTK`, `card_number`, `cvv`, `card_holder_id`, `myid`, `credit_card_number`, `card_holder_id_number`, `identity_number` |
| Autra     | empty, registered in `TrailWithholdingConvention.THE_DELIVERIES_WHOSE_BODY_HOLDS_NOTHING_TO_WITHHOLD`                          |
| Azericard | empty, registered in `TrailWithholdingConvention.THE_DELIVERIES_WHOSE_BODY_HOLDS_NOTHING_TO_WITHHOLD`                          |
| Worldline | none: it mints no delivery                                                                                                     |

### Delivery key matching

- A delivery declaration is matched the way the redactor that module hands `SENSITIVE_DELIVERY_FIELDS` to matches a
  key, read of that field and not of the response declaration beside it.
- Autra, azericard, grow, stripe and tranzila all hand it to `Redaction.redact`: a recorded name is met by a declared key
  equal to it or by a declared path ending in that segment, and a bracketed key is a key of its own, as in the response
  direction.
- Stripe is the module this separates: its responses go to its own `withholding` methods and its deliveries to
  `Redaction.redact`, so its two directions are compared differently.
- A delivery declaration handed to redactors that do not match a key the same way fails the build.

### Empty declarations and fields delivered in the clear

- An empty declaration's registration carries the reason that every field of that body is one this build keeps
  readable. The registration is the decision; the gate reports only that nobody made it. For an empty declaration the
  gate alone carries the application: it redacts nothing, so no unit test of a row can tell it from applying nothing.
- A field a module delivers readable on purpose is recorded in
  `TrailWithholdingConvention.THE_FIELDS_A_MODULE_DELIVERS_IN_THE_CLEAR`: autra's `userDocument`, azericard's `TOKEN` and
  azericard's `P_SIGN`. Nothing is required to be recorded there, so a recording is a claim, and it is read back as one:
  a class of that module which mints a delivery names that constant, and the module's delivery declaration withholds it
  in no delivery.
- The key a body is finally published under may be composed at run time and reaches the gate as no constant, so the
  gate reads the name a minting class holds, and the unit test of the row states the key.
- Azericard's `TOKEN` is the 28-character handle this simulator mints for a stored card: that card's own
  `ProviderObjectIdentity`, and the handle `AzericardObjectActions.A_STORED_CARD_IS_NOT_A_TRANSACTION` tells a tester to
  pay with. Withholding it from the delivery row would remove nothing and cost a tester the one row they can read it
  from: azericard's request declaration names the card data and never the `TOKEN`, so the token-route call a tester
  makes with it keeps it in full one row later, and `AzericardProvider.relatedObjectsOf` hands it to the object screen,
  which redacts nothing. Grow withholds its own card token in both directions, under `CARD_TOKEN` and
  `data[cardToken]`; azericard keeps the handle readable because addressing a stored card by its id is a capability of
  this product.
- Azericard's `P_SIGN` is the MAC this gateway computes with its own key, which the holder of the public key can
  recompute. Comparing the MAC it sent with the MAC it was answered is the work a tester does against this contract.
