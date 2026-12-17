# Screens and the Rules Around Them

The `/ui` screens are for testers, developers and support engineers. They seed data, watch live flows, finish hosted
pages, trigger callbacks and reproduce scenarios without any change to the client application. A first payment, by call
and by clicking, is [`../quickstart.md`](../quickstart.md).

| Question                                                                        | File                                                         |
|---------------------------------------------------------------------------------|--------------------------------------------------------------|
| Who may reach the UI and the control API, what is never logged, how it is run   | [`security-and-runtime.md`](security-and-runtime.md)         |
| What state is kept, how test runs isolate it, what a scenario rule is           | [`state-runs-and-scenarios.md`](state-runs-and-scenarios.md) |
| What every screen must and must not do; how a form field is drawn and refused   | [`screen-rules.md`](screen-rules.md)                         |
| Why no screen prints a working payer address, and which gates hold that         | [`payer-addresses.md`](payer-addresses.md)                   |
| What each screen shows and offers                                               | [`screens.md`](screens.md)                                   |
| How a provider adds a screen of its own                                         | [`contributing-a-screen.md`](contributing-a-screen.md)       |

## Route Separation

- Three route groups: provider-compatible APIs (`/v1/payment_intents`, `/api/light/server/1.0/...`,
  `/v2/{merchantId}/payments`, ...), the control API (`/__simulator/{provider}/...`) and the UI (`/ui/...`).
- Provider routes never return simulator-native payloads. Control and UI routes may.
- A UI action calls the same application service as the matching control route.
- A provider state change appears in the audit at once.
- The UI shows the surface that created each object as its `origin`: `PROVIDER_API`, `CONTROL_API`, `UI` or
  `SCHEDULED_JOB`.
