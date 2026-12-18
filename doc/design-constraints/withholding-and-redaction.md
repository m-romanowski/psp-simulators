# Withholding, Redaction and Diagnostics

What a diagnostic may say, and what the trail keeps of an answer or a delivery. The gate named throughout is
`verifyEveryProviderWithholdsWhatItAnswers`, which runs `src/test/.../documentation/TrailWithholdingConvention` over
the compiled classes. Keyed-exchange bodies are withheld the same way ([idempotency.md](idempotency.md#body)). A payer
page's address is the floor of the response declaration ([payer-pages.md](payer-pages.md#the-address-is-the-withholding-floor)).

## A diagnostic names the field, never the value

- Validation errors, log lines and messages name the property path, the field or the rule. They never include the
  value. This applies to configuration validation, request binding, signature verification and audit rendering.
- Spring's `Errors.rejectValue` keeps the value (`rejected value [...]`), so configuration validation uses
  `Errors.reject` with the path in the message.
- The rule covers diagnostics, not form state. An input field may show back what its reader typed.
- A redacted entry keeps its key, and one fixed-length marker per value sent. Key matching ignores case.
- Reasons: a redacted value is redacted the same way wherever that happens
  ([ui, Non-functional requirements](../ui/security-and-runtime.md#non-functional-requirements)), secrets arrive as
  values that something validates, and the configuration surface carries credentials
  ([core, Account Keys](../core/configuration.md#account-keys)).
- A run bundle withholds a secret rather than redacting it
  ([ui, Non-functional requirements](../ui/security-and-runtime.md#non-functional-requirements)).

## Response declarations

Every provider declares what its answers are withheld under.

- Each provider module declares `SENSITIVE_RESPONSE_FIELDS` in one class of its own package. Every class of that module
  which writes an `OUTBOUND_RESPONSE` row reads that declaration. A provider added with no declaration, or with a class
  that answers around it, fails the build.
- Where a module registers a decision in a `TrailWithholdingConvention` register instead of withholding, the
  registration is the decision, and the gate reports only that nobody made it.
- A row is read as carrying the `AuditDirection` named where it is built and in the methods of its own class that reach
  that builder. A row-building method whose direction no reaching method names fails the build, because the gate could
  read no direction for it and its class would drop out of the set the gate examines.
- A module's declaration is read from what one of its own classes stores into its own field of that name. A store into
  another class's field declares nothing, and a class storing into its own declaration twice is refused.
- The gate checks that every answering class reads and applies the declaration, even where its keys can match nothing
  in the body that class hands the trail: grow's payer page, whose row is keyed `normalizedStatus`, or a module that
  declares no key at all (`AzericardFields.SENSITIVE_RESPONSE_FIELDS`).
  Whether the keys match is asserted by that row's unit test, which must also assert the recorded key: the key a name
  is finally published under is composed at run time, and the gate cannot see it.
- A response header is outside this mechanism: the declaration is applied to the body a module hands the trail, and a
  row's headers are what the delivery carried. Example: worldline's rows keep its `Location`, naming the created
  payment's own resource.

### Response key matching

The comparison follows each module's own redactor, read for each declaration separately, because one module may hand
its two declarations to different redactors.

- `Redaction.redact` matches a whole key: a published name is met by a declared key equal to it, or by a declared path
  ending in it. Example: grow's `data.url` covers the `url` its flattened body is keyed under, and a bracketed key would
  not.
- A module with its own redactor is compared by that redactor's rule. Example: Stripe's own `withholding` reads the last
  segment of every key, so stripe's responses are compared that way.

## Delivery declarations

Every provider declares what its deliveries are withheld under, and composing a body is what owes a declaration.

- The body delivered to a tester's endpoint is kept as a trail row under `OUTBOUND_WEBHOOK_ATTEMPT`,
  `OUTBOUND_WEBHOOK_DROPPED` or `OUTBOUND_WEBHOOK_NOT_SENT`. Every such row is written from `WebhookPayload.sanitizedBody`,
  never from the wire bytes, so a tester reads the withheld body the provider handed over. Every method that writes such
  a row must read `sanitizedBody`.
- Each module that mints such a body declares `SENSITIVE_DELIVERY_FIELDS` in one class of its own package, and every
  class of it that composes one reads that declaration. Example: grow withholds `data[processToken]`,
  `data[transactionToken]`, `data[cardToken]` and `data[customFields][cField1]` (`provider/grow/GrowFields.java`).
- A minting class is found by its construction of `WebhookPayload`, not by a row's direction: the kernel keeps the row,
  so no provider class names a delivery direction.
- A class that mints a payload out of a body another class already withheld, by reading it back through
  `sanitizedBody`, composes no field and is held to no declaration. Example: `StripeWebhookRendering`, which re-signs
  the event stripe's scheduling class already withheld.
- Composing, not minting, obliges a module to withhold a field or register that it has none.
- A module whose delivered body holds nothing to withhold declares an empty set and is registered in
  `TrailWithholdingConvention.THE_DELIVERIES_WHOSE_BODY_HOLDS_NOTHING_TO_WITHHOLD`, with the reason every field of that
  body is one this build keeps readable (azericard, for example,
  [a registration is the decision](#response-declarations)). An empty declaration redacts nothing, so no unit test of a
  row can tell applying it from not: that gate alone carries it.

### Delivery key matching

- A delivery declaration is matched the way the redactor that module hands `SENSITIVE_DELIVERY_FIELDS` to matches a
  key, read of that field and not of the response declaration beside it.
- Through `Redaction.redact`, a recorded name is met by a declared key equal to it or by a declared path ending in that
  segment, and a bracketed key is a key of its own, as in the response direction.
- One module's two directions may be compared differently. Example: stripe's responses go to its own `withholding`
  methods and its deliveries to `Redaction.redact`.
- A delivery declaration handed to redactors that do not match a key the same way fails the build.

### Fields delivered in the clear

- A field a module delivers readable on purpose is recorded in
  `TrailWithholdingConvention.THE_FIELDS_A_MODULE_DELIVERS_IN_THE_CLEAR`, with its reason. Nothing is required to be
  recorded there, so a recording is a claim, read back as one: a class of that module which mints a delivery names that
  constant, and the module's delivery declaration withholds it in no delivery.
- Example: azericard's `TOKEN` is the 28-character handle this simulator mints for a stored card (its
  `ProviderObjectIdentity`, the handle `AzericardObjectActions.A_STORED_CARD_IS_NOT_A_TRANSACTION` tells a tester to pay
  with). Withholding it would cost a tester the one row they can read it from and remove nothing: azericard's request
  declaration names the card data and never the `TOKEN`, so the token-route call made with it keeps it one row later,
  and `AzericardProvider.relatedObjectsOf` hands it to the object screen. Grow, by contrast, withholds its card token in
  both directions (`cardToken`, `data[cardToken]`). Azericard keeps the handle readable because addressing a stored card
  by its id is a capability of this product.
- Example: azericard's `P_SIGN` is the MAC this gateway computes with its own key, which the holder of the public key can
  recompute. Comparing the MAC sent with the MAC answered is the work a tester does against this contract.
