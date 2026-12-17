# Payer Addresses

A screen finishes a hosted page by the id it printed. No screen source or template writes a payer page's address, and
no screen prints a working one. What a payer follows is the page's route plus a one-time link token. Each gate below
reads what the providers declare, not a list of provider vocabulary.

| Gate                                        | What it holds                                                                |
|---------------------------------------------|------------------------------------------------------------------------------|
| `verifyNoPayerUrlOnAScreen`                 | UI templates and `dev.marcinromanowski.pspsim.ui` sources                    |
| `verifyEveryProviderWithholdsWhatItAnswers` | the trail: each provider's `SENSITIVE_RESPONSE_FIELDS`                       |
| `verifyNoPayerUrlAmongRelatedObjects`       | the compiled calls from every place a provider builds a `ProviderObjectState` |
| `NoWorkingPayerAddressOnAScreen`            | every `/ui` page a journey test reads                                        |

## Screens and Templates

- `verifyNoPayerUrlOnAScreen` takes the address of the payer page each provider declares as
  `ThePayerStep.APageThisSimulatorServes` out of the compiled declaration, and refuses a template of this UI or a
  `dev.marcinromanowski.pspsim.ui` source that hardcodes it.
- A provider that serves a page as `text/html` and declares none fails the same gate, so the set of addresses cannot
  fall behind the providers without an edit in core; simulator decision.
- Two places in the shipped product print a payer page's route and are inside the floor: the sentence
  `ThePayerStep.APageThisSimulatorServes.asATesterReadsIt` returns, which `OriginationForm.wayOf` puts in the
  origination wizard, and the correlation table's route of a recorded hit.

## The Trail

The link token is withheld from every trail a tester reads, under `SENSITIVE_RESPONSE_FIELDS` per provider.
`verifyEveryProviderWithholdsWhatItAnswers` requires every provider to declare it, to apply it at every row it answers a
client with, and to name the address of the page it serves a payer in.

That is a rule about the trail, not about every screen. A provider's `relatedObjects` is prose handed to the object
screen, which redacts nothing, so a working payer address put there would be printed in full. The next gate covers it.

## Related Objects

`verifyNoPayerUrlAmongRelatedObjects` reads each declared payer page's address out of the compiled
`ThePayerStep.APageThisSimulatorServes`, walks the compiled calls out of every place a provider module builds a
`ProviderObjectState`, and fails when a method reached that way carries a string literal that is the address of the
page that same module declares. The refusal names the whole path from the state to the literal.

- Every string constant of that closure is read, map entry names included: telling a key constant from a value constant
  needs an operand stack the gate does not simulate. A module naming its own payer route anywhere in the closure is
  refused, whichever side of the `put` it lands on.
- A module naming another module's route is no offence: that path is answered for another provider's object and carries
  no token this module mints.
- It reads no value of any run, so client free text cannot fail it. Autra's `description`, `orderId` and `nickname`,
  Worldline's `merchantReference` and `merchantCustomerId` and Azericard's `order` are pattern-validated nowhere; a
  run-time refusal over any of them would answer a 500 on the control read, the object screen, the timeline, the
  correlation screen and the inspector for an object the provider accepted.
- It is a build gate because the address Worldline computes at run time passes `verifyNoPayerUrlOnAScreen`, which
  sweeps sources and templates only, and because a provider added later is held by compiling rather than by an edit to
  a list.
- Keeping the address out of that map costs nothing: the `hostedTokenizationId` it is built from is the row's own
  `providerObjectId`, and a tester finishes the page through the payer step on the object's own screen.

### Shapes Missed on Purpose

Each is named in the gate's own refusal, which counts them from the length of the list it joins them out of.

| Shape                                                                                         | Note |
|-----------------------------------------------------------------------------------------------|------|
| an address computed into a static field at class initialisation                               |      |
| an address stored on a persisted row and handed over from there                               | No module keeps one: each address is built where it is answered (V81 dropped Grow's `hostedPageUrl` and Autra's `hostedCardUrl`). Listed because a later provider could keep one. Not closed over the name the value is handed over under, because `successUrl`, `cancelUrl` and `notifyUrl` are Grow's names for the merchant's own addresses, registered as readable in `TrailWithholdingConvention.THE_ADDRESSES_A_MODULE_MAY_ANSWER_IN_THE_CLEAR`; simulator decision. |
| an address assembled from literals too short to name a whole path segment of a declared route |      |
| a value the address floor admits                                                              | A route counts only where nothing but an address leads up to it and the value ends where the route does: at its end, or at a `?` or `#`. This keeps a refusal message, a quoted vendor example and a longer path this build answers nowhere from failing it. |
| a call the closure does not follow, because no body is compiled for the method under the owner the call names | Lets through an address minted behind an interface, an abstract method, or the abstract method an enum leaves to each of its constants. |

The closure stops at no such call in this build. `name()` and `ordinal()` read on an owner whose superclass is
`java.lang.Enum` reach a body of that class, because `java.lang.Enum` declares both final; a constant's name is an
identifier with no `/` and its ordinal is no string. The gate counts those reads apart from the calls it did not follow
rather than excusing them. A call left in the unfollowed list is an address the gate would not see.
`RelatedObjectAddressConventionTest` compiles a provider module that mints one behind each kind of bodiless declaration.

## Journey Sweep

What the build cannot read, a journey does. `JourneyClient.page` hands every `/ui` page it serves that names a provider
in its query to `NoWorkingPayerAddressOnAScreen`, which splits the page into the values printed on it and holds each
against the same address floor, for the payer pages that provider declares.

- Reach is the client, not a method name: every reader in `dev.marcinromanowski.pspsim.journey` is covered. Readers
  outside it, such as `FollowUpUiIntegrationTest`, use their own client and are not.
- That costs no detection. The four screens that read an object's related map, `ObjectScreen`, `TimelineScreen`,
  `CorrelationScreen` and `InspectorScreen`, print the same map of the same object, so a swept read of the object's
  own screen stands for all of them. The objects listing prints no value of that map, and `/ui/timeline` prints one only
  where a `key` selects that object as its subject. `EveryScreenThatPrintsARelatedObjectTest` pins those four classes
  and the three templates that name the map, so a fifth reader forces the question whether a journey opens its object.
- Showing the sweep refuse an address kept on a row needs a provider given such a component first, because no module
  keeps one.
- A page this simulator serves a payer is not under `/ui` and is not swept: it carries its own address as the action of
  the form a payer submits.
- The route as the wizard promises it is no offence, nor is any value carrying the brace of a path variable. The wizard
  prints that route in the sentence promising the page; a variable's segment reads as any run of non-separator
  characters, so the comma of that sentence stands where an identifier would; and a browser asking for a segment
  spelled `{hostedCardSessionId}` reaches nothing this build mints.
- A provider declaring `NoPageThisSimulatorServes` is registered as serving none rather than missing from the register.
  A provider in neither register is refused. `the_pages_a_module_declares_are_the_pages_its_own_screens_are_swept_for`
  holds both registers to the declarations at run time.

Limits:

- The sweep reads values of a run, so a value a tester typed into a field the screen reads back is refused like one the
  module composed, and so is a merchant's own address that ends where a route of this build does.
- It compares paths, not hosts. A host floor was measured worse than none: providers mint the address from
  `simulator.public-base-url` (`http://localhost:8080`) while a journey's server answers on a port of the run, so
  comparing hosts read Grow's live leak as somebody else's address and passed it.

## Not Covered

No gate reads the tester-facing prose a provider supplies as `NoPageThisSimulatorServes(whatStandsInItsPlace)`, which
is rendered on the same screen, so a provider writing its own payer URL into that sentence passes. Inference from where
the gates sweep, not a published rule.
