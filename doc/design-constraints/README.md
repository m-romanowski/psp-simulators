# Design Constraints

For someone adding or changing a provider: what the kernel does for a provider, what the provider must do itself, and
why. Each rule exists because at least one provider contract breaks an assumption shared code would otherwise make.
Grow is not the baseline: where two contracts take one rule differently, both shapes are recorded.

| Question                                                                                                           | File                                                                     |
|--------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| Where does authentication run? How are the operation and the test run found? Who renders the bytes and the errors? | [provider-routes.md](provider-routes.md)                                 |
| What answers an unserved address, an unanswered method or a failure nothing planned for? What does it record?      | [unanswered-requests.md](unanswered-requests.md)                         |
| How is account configuration parsed, refused, stored and reset?                                                    | [accounts-and-transactions.md](accounts-and-transactions.md)             |
| How is an object identified, and how are its money and status kept?                                                | [objects-and-money.md](objects-and-money.md)                             |
| How are rows ordered, and where may time and randomness be read?                                                   | [objects-and-money.md](objects-and-money.md#ordering-and-time)           |
| What must a payer page's session and address do?                                                                   | [payer-pages.md](payer-pages.md)                                         |
| How does the kernel record a request made under an idempotency or duplicate key?                                   | [idempotency.md](idempotency.md)                                         |
| How is a webhook rendered, acknowledged, claimed and sent?                                                         | [webhooks.md](webhooks.md)                                               |
| How is a scenario story keyed, what may a rule match, and where does a transport fault act?                        | [scenarios-and-faults.md](scenarios-and-faults.md)                       |
| What may a diagnostic say, and what does the trail withhold of an answer or a delivery?                            | [withholding-and-redaction.md](withholding-and-redaction.md)             |

Evidence labels are defined in [Evidence Classes](../core/README.md#evidence-classes). In this area a live probe is
measured against this simulator, and an inference is read off its code. Code paths are relative to
`src/main/java/dev/marcinromanowski/pspsim/`.
