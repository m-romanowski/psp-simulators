# Screens and the rules around them

The `/ui` screens are for testers, developers and support engineers. They seed data, watch live flows, finish hosted
pages, trigger callbacks and reproduce scenarios without any change to the client application. A first payment, by call
and by clicking, is [`../quickstart.md`](../quickstart.md). State, test runs and scenario rules are core facts:
[`../core/README.md`](../core/README.md).

| Question                                                                      | File                                                   |
|-------------------------------------------------------------------------------|--------------------------------------------------------|
| Who may reach the UI and the control API, what is never logged, how it is run | [`security-and-runtime.md`](security-and-runtime.md)   |
| What every screen must and must not do                                        | [`screen-rules.md`](screen-rules.md)                   |
| How a form field is drawn, hinted and refused                                 | [`forms-and-refusals.md`](forms-and-refusals.md)       |
| Why no screen source writes a payer address, and what holds that              | [`payer-addresses.md`](payer-addresses.md)             |
| What each screen of the rail shows and offers                                 | [`screens.md`](screens.md)                             |
| How a provider adds a screen of its own                                       | [`contributing-a-screen.md`](contributing-a-screen.md) |

## Route separation

- Three route groups: provider-compatible APIs (`/v1/payment_intents`, `/api/light/server/1.0/...`,
  `/v2/{merchantId}/payments`, ...), the control API (`/__simulator/{provider}/...`) and the UI (`/ui/...`).
- Provider routes never return simulator-native payloads. Control and UI routes may.
- A UI action calls the same application service as the matching control route.
- A provider state change appears in the audit at once.
- The UI shows the surface that created each object, its `origin`
  ([State response rules](../core/payment-objects.md#state-response-rules)).

What `/ui` answers where no screen did (the control API's and `/`'s:
[faults and error shapes](../core/errors.md#faults-and-error-shapes)):

| Fault                                         | Answer                                                                                                                                                                                              | Evidence                        |
|-----------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------|
| an address not served, browser `Accept`       | the `not-served` page inside the screens' shell, carrying the cause chain where nothing decided the status (`ui/TheScreenAnErrorIsDrawnOn.java`, `ui/WhatAScreenCouldNotDo.java`)                   | simulator decision |
| a method an address does not answer, browser `Accept` | `302` with `Location` back to the address a refresh lands on, and an empty body, not the `not-served` page: `POST`, `PUT` and `TRACE` on `/ui/dashboard` (`ui/TheScreenAnErrorIsDrawnOn.java`, `ui/WhereARefreshLands.java`) | measured against this simulator |
| a `Content-Type` no route reads               | not a fault: no screen reads a body through a message converter (every screen route binds query or form parameters), so the screen answers its page. `POST /ui/configuration/account` with `Content-Type: text/plain` answers `200` and the page | measured against this simulator |
| any, JSON `Accept`                            | Spring Boot's envelope widened by `message`, `provider`, `testRunId` and `theRunItWasIn`, and by `causes` where nothing decided the status. No screen publishes an answer for a JSON `Accept`        | measured against this simulator |
