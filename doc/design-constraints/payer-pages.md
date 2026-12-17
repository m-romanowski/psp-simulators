# Payer Pages

What a provider that serves a payer page must do: how its session starts, where its address is built, and what the
trail withholds of it. How screens and related objects keep the address out is in
[ui, Payer addresses](../ui/payer-addresses.md).

## Hosted sessions

The hosted-session lifecycle is not uniformly create, url, complete. Example: Grow returns a hosted URL from a
server-to-server create ([grow, Create Hosted Payment Process](../providers/grow/hosted-payment.md#create-hosted-payment-process)),
while Azericard publishes no URL: its card storage is a signed browser post to `/token/cgi_link` carrying 3-D Secure
browser data, with no published TTL
([azericard, Card Storage and Stored-Card Payment](../providers/azericard/stored-cards.md#card-storage-and-stored-card-payment)).
Stripe completes a SetupIntent through a client-secret flow
([stripe, SetupIntents](../providers/stripe/payment-lifecycle.md#setupintents)).

## The address is built where it is answered

- A provider that answers a hosted URL builds it from the token on the row and `simulator.public-base-url`, where it is
  answered. Example: grow builds `url` from `hosted_link`.
- No row keeps the built address (`V81__a_payer_page_address_is_built_and_not_kept.sql`). Reason: the row keeps the
  token the address is built from, so a stored address is a derived value only its own mapper and insert touch. A
  stored address is also a shape `verifyNoPayerUrlAmongRelatedObjects` misses
  ([ui, Shapes missed on purpose](../ui/payer-addresses.md#shapes-missed-on-purpose)).

## The address is the withholding floor

- A provider that serves a payer page declares it as `ThePayerStep.APageThisSimulatorServes`. Its name says in its own
  words that it is an address, and it may carry the one-time token a payer completes a payment with (grow's does).
- A published name whose own words include `url`, `uri`, `link`, `href` or `location` is either withheld under the
  module's `SENSITIVE_RESPONSE_FIELDS` or registered in
  `TrailWithholdingConvention.THE_ADDRESSES_A_MODULE_MAY_ANSWER_IN_THE_CLEAR` against the one provider that publishes
  it, with the reason that address is no secret of that provider
  ([a registration is the decision](withholding-and-redaction.md#response-declarations)).
- Token- or secret-shaped names are not covered: across the modules such a name names an account setting, an
  environment variable, a persona or a database column far more often than a field an answer carries, so a floor over
  those words would be a guess with a registry larger than the rule.
- A provider that answers no address for its page is registered in
  `TrailWithholdingConvention.THE_PAGES_WHOSE_ADDRESS_NOTHING_ANSWERS`. Example: a payer reaches azericard's page because
  the merchant posts their browser to the gateway address it configured; what a merchant may not forge is the `P_SIGN`
  it computes.
- An address published under two names is withheld under both. Example: worldline's `hostedTokenizationUrl` and the
  deprecated-but-populated `partialRedirectUrl`. Its page asks for no token and is reached by `hostedTokenizationId`
  alone, which the same trail row keeps as the object it names, so for worldline the withholding keeps the address out
  of the body and nothing more: the floor holds the module to withholding every field that carries the address, not to
  the address being secret.
- The declaration governs only the trail. Keeping the address out of `relatedObjects` is held by
  `verifyNoPayerUrlAmongRelatedObjects` ([ui, Related objects](../ui/payer-addresses.md#related-objects)).
