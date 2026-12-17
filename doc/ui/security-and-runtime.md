# Security and runtime

## Security model

- No login for the UI or the control API, and no token or setting for one (`kernel/startup/SimulatorProperties.java`).
  The simulator binds only to configured internal interfaces, behind a VPN, a private network or a local firewall, and
  never faces the public internet. Isolation is the network's job alone.
- Never logged: a full PAN, CVV/CVC, bearer token, private key, PSP signing secret or one-time token.
- Provider authentication behaves as each provider's contract says.
- Permissive authentication, which accepts invalid or absent credentials, is a per-provider, test-only mode, off by
  default and shown in the UI. A provider that has one names its setting in its own doc; for example
  `worldline.authentication` = `THE_SIGNATURE_IS_NOT_VERIFIED` skips the HMAC check but still requires an `apiKey` that
  names the account.
- The `X-Simulator-Test-Run-Id` header only chooses a test run. It weakens no credential or signature check.
- An invalid credential or signature is produced only by sending one: no scenario action answers either
  (`ScenarioGrammar.theDeclarableActionTypes`). The refusal is a trail row whose `refusal` says what it refused instead
  of naming an object (`RefusalSubject.NoObjectWasNamed`, [Audit trail](../core/audit-trail.md#audit-trail)).
- An outbound callback's signature is corrupted or omitted by an account setting: Stripe `webhookSignature`
  (`StripeWebhookSigning.EMISSION_SETTING`) and Azericard `azericard.callback-signature` (`AzericardCallbackSignature`).

## Non-functional requirements

- One application container and one PostgreSQL container, nothing else. The root `compose.yaml` starts exactly those
  two and builds the application's image itself, so a machine with only Docker can run it.
- Configuration comes from environment variables and files. Startup fails fast on invalid key or signing configuration.
  A permissive mode is an account setting written at runtime, so it exempts nothing from that check.
- The health endpoint reports database and scheduler readiness.
- The application sets no MDC and logs one line of its own: a request no provider and no part of the simulator claims
  (`kernel/http/WhoeverWasAsked.java`, `WHAT_THE_SERVER_LOG_SAYS`). Provider, test run id, account, the id the provider
  answered with and the scenario id are on the audit trail instead (`kernel/audit/AuditRecord.java`). UI actions are
  audited.
- One mechanism redacts for the screens and the audit trail: a sensitive key's value becomes `[redacted]`
  (`kernel/credentials/Redaction.java`). An audit export carries each row as recorded
  (`kernel/repro/RecordedExchange.java`). A run bundle withholds a secret rather than redacting it, and names the
  withheld field in `secretsItDoesNotCarry` (`kernel/bundle/PortableAccount.java`).
