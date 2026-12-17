# Scenarios and Transport Faults

How a scenario story is keyed and locked, what its rules may match, and where a transport fault acts. The scenario
grammar is in `doc/core/README.md`, "Scenario rules".

## Story keys

A multi-step scenario is keyed on a flow the provider names, not on the object a request addresses. The provider
supplies the story key, and the kernel treats it as opaque. One Grow payment addresses a `processId` and a
`transactionId` (`doc/providers/grow/README.md`, "Minimum API Surface"). An Azericard payment is addressed by different
field sets (`doc/providers/azericard/README.md`, "Transaction Status", "Sales Completion").

|                            | Grow                                             | Azericard                                                                                                                         |
|----------------------------|--------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------|
| flow key                   | the process id, drawn by the simulator           | `(TERMINAL, ORDER)`, chosen by the merchant                                                                                       |
| drawn before the decision  | yes, `CreatePaymentProcess` claims the id first  | no. `INT_REF` is claimed only on the path that stores an object                                                                   |
| key form                   | `GrowStoryKey.ofProcess`                         | `AzericardStoryKey.ofPayment`: `payment:` + the terminal's length + terminal + separator + order. The length keeps the pair injective |

- The key must be resolvable **before** the operation, because a pre-effect fault decides without running it.
- Drawing an id is not running the operation. A drawn id is **claimed** under a uniqueness constraint, never probed
  first, and is never released.
- The key is also the lock. One flow contends with itself. Two flows contend only when a story is keyed on the test run.
- A key names its space. `StoryKey` refuses a key without `<space>` + `StoryKey.NAMES_THE_SPACE`. A space name is
  lower-case letters, digits and hyphens, starting with a letter. The story table enforces the same rule. The kernel
  cannot check that the space is the right one.
- A rule declares `keyedOn`: the flow (the default) or the whole test run. A column holds this, not a sentinel inside the
  key. Steps of one story must declare the same key.
- A decision locks only the keys it reads, in an order the key fixes.
- How configuration checks a story key before storing: [accounts-and-transactions.md](accounts-and-transactions.md#refused-before-anything-is-written).

## Request rules and delivery rules

A rule matches a request or a delivery, and nothing matches both.

- Actions come in two sealed sub-interfaces: request actions and delivery actions. Each decision point switches
  exhaustively over its own kind.
- A delivery carries a merchant, a provider object and, for some providers, an event type. A delivery rule that narrows
  on an order, customer, payment method, amount, currency, operation or header is refused when written, and the database
  refuses it too.
- The shaping rule's id is stored on the delivery, so every audit row the delivery produces carries it. A withheld
  delivery is written to the trail when it is withheld.
- Three delivery actions are configurable as scenarios: `DELIVERY_DELAYED`, `DELIVERY_DUPLICATED` and
  `DELIVERY_DROPPED` (`doc/core/README.md`, "Common Webhook and Callback Delivery").
- Out of order needs two deliveries. It is composed from `DELIVERY_DELAYED` by holding the earlier one back, not a fourth
  action. A provider with one callback per object says it has nothing to reorder.

## Where a transport fault acts

Both placements exist, because a lost response (`capture-accepted-response-lost`) and a request that never took effect
(`psp-5xx-then-success`) are different facts.

| Placement                     | What runs                                                                                                                                                                                     |
|-------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| after the operation           | fault injection runs after provider rendering and signing, so it can truncate or corrupt a valid signed body, or drop the connection. The operation ran and its state is written. Only the delivery is lost (`doc/core/README.md`, "Scenario rules", `doc/providers/azericard/README.md`, "Error and Fault Scenarios") |
| instead of the operation      | no operation runs: no ledger row, status change or object is written. The inbound and outbound audit rows and the story's new state are still written                                       |

- `TransportFault.answeredWithoutTheOperation` decides whether a fault can take the second placement. Only
  `SERVER_ERROR` can; the other faults transform rendered bytes or delay them. A rule that asks for anything else is
  refused when written.
- The status is always 500–599 and is never chosen by the provider.
- `delivered.transportFault` on the audit row carries the fault and its placement. `INSTEAD_OF_THE_OPERATION` can only
  be stored with `SERVER_ERROR` and an `UNKNOWN` outcome.

## A transport-fault 5xx is the gateway's

- A `SERVER_ERROR` answers a short non-empty sentence under `Content-Type: text/plain; charset=utf-8`
  (`kernel/fault/GatewayAnswer.java`). The kernel writes the same bytes for every provider and both placements.
- It is not a provider error envelope, which would claim the provider answered. The body must not be empty, because
  `stripe-java` throws a `NullPointerException` on an empty 5xx body instead of an `ApiException`.
- The body never says which placement happened: a real edge 5xx cannot tell the caller whether the provider processed
  the request.
- This is a floor, not a universal rule. Worldline's own `502` is an `errors[]` body that a Worldline operation renders
  (`doc/providers/worldline/README.md`, "Error Shape"). The content type tells the two apart.
- A `DELAYED_RESPONSE` cut short answers the same way, under `text/plain; charset=utf-8`, in each provider controller
  (`provider/grow/GrowLightApiController.java`):

| Cut short by            | Status |
|-------------------------|--------|
| `RESET_WHILE_HELD` (the run was reset)          | `503` |
| `STOPPING_WHILE_HELD` (the simulator is stopping) | `503` |
| `UNDELIVERED` (the request deadline passed first) | `504` |

- Every `FaultedDelivery` names a non-null content type. `Connection: close` is sent only when the body is incomplete.
