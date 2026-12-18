# Documentation

| Path                                                    | What it answers                                                                                     |
|---------------------------------------------------------|-----------------------------------------------------------------------------------------------------|
| [`quickstart.md`](quickstart.md)                        | a first payment, by call and by clicking                                                            |
| [`core/`](core/README.md)                               | the control API, test runs, configuration, fixtures, scenarios, objects, audit, callbacks, bundles  |
| [`design-constraints/`](design-constraints/README.md)   | what the kernel does for a provider, what a provider must do itself, and why                        |
| [`ui/`](ui/README.md)                                   | what the screens show and must do, the security model, and how a provider contributes a screen      |
| [`providers/`](providers/)                              | one directory per provider: the vendor's contract and where the simulator departs from it           |
| [`providers/autra/`](providers/autra/README.md)         | Autra: OAuth, card acquiring, Pix Checkout and Pix Banking                                          |
| [`providers/azericard/`](providers/azericard/README.md) | Azericard: the signed gateway form post, payer page, card storage and callback                      |
| [`providers/grow/`](providers/grow/README.md)           | Grow / Meshulam: the hosted payment process, holds, stored-card charges, refunds, callbacks         |
| [`providers/stripe/`](providers/stripe/README.md)       | Stripe `/v1`: intents, payment methods, customers, refunds, versions, expansion, webhooks           |
| [`providers/tranzila/`](providers/tranzila/README.md)   | Tranzila: the card API, 3-D Secure, Handshake V2, DirectNG, Hosted Fields and lookups               |
| [`providers/worldline/`](providers/worldline/README.md) | Worldline Direct: hosted tokenization, stored-token payments, maintenance operations, webhooks      |
