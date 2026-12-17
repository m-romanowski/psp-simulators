# Design Constraints

The rules the kernel imposes on every provider implementation: what the kernel does for a provider, what the provider
must do itself, and why. Each rule exists because at least one provider contract breaks an assumption shared code would
otherwise make. Grow is not the baseline: where two contracts take one rule differently, both shapes are recorded. This
is the merge checklist for provider-neutral code: routing, filters, request binding, response rendering, error handling,
persistence, status mapping and fault injection.

| Question                                                                                                            | File                                                             |
|---------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------|
| Where does authentication run? How are the operation and the test run found? How do route aliases route?            | [provider-routes.md](provider-routes.md)                         |
| Where is the outcome of a response, who renders its bytes, and which error shapes exist?                            | [provider-routes.md](provider-routes.md)                         |
| What answers an unserved address, an unanswered method, or a failure nothing planned for? What does it record?      | [unanswered-requests.md](unanswered-requests.md)                 |
| How does the control API answer a failure, an unreadable body, or an address it does not serve?                     | [control-api-faults.md](control-api-faults.md)                   |
| How is account configuration parsed, refused, stored and reset?                                                     | [accounts-and-transactions.md](accounts-and-transactions.md)     |
| How is an object identified, its money and status kept, its rows ordered, and the clock read?                       | [objects-money-and-time.md](objects-money-and-time.md)           |
| How are duplicates handled, and how does the kernel record a keyed exchange?                                        | [idempotency.md](idempotency.md)                                 |
| How is a webhook or callback rendered, acknowledged, claimed and sent?                                              | [webhooks.md](webhooks.md)                                       |
| How is a scenario story keyed, what may a rule match, and where does a transport fault act?                         | [scenarios-and-faults.md](scenarios-and-faults.md)               |
| What may a diagnostic say, and what does the trail withhold of an answer or a delivery?                             | [withholding-and-redaction.md](withholding-and-redaction.md)     |

## Conventions

- A citation `doc/<path>, "Heading"` names the provider or core document that is the evidence for a rule.
- Evidence labels separate a published rule from this simulator's own choice: `published rule` (the vendor publishes
  it), `simulator decision` (no vendor publishes an answer and this simulator chose one), `live probe` (measured against
  a running simulator), `inference` (read off the code, not measured).
- Code paths are relative to `src/main/java/dev/marcinromanowski/pspsim/`.
