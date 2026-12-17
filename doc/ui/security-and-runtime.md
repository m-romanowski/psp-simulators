# Security and Runtime

## Security Model

- No login for the UI or the control API, and no token or setting for one (`kernel/startup/SimulatorProperties.java`).
  The simulator binds only to configured internal interfaces, behind a VPN, a private network or a local firewall, and
  never faces the public internet. Isolation is the network's job: a shared environment that is not network-isolated
  enough has nothing in the application to fall back on.
- Never logged: a full PAN, CVV/CVC, bearer token, private key, PSP signing secret or one-time token.
- Provider authentication behaves as each provider's contract says.
- Permissive authentication, which accepts invalid or absent credentials, is a per-provider, test-only mode, off by
  default and shown in the UI. Only Worldline has one: `worldline.authentication` = `THE_SIGNATURE_IS_NOT_VERIFIED`
  skips the HMAC check but still requires an `apiKey` that names the account.
- The `X-Simulator-Test-Run-Id` header only chooses a test run. It weakens no credential or signature check.
- An invalid credential or signature is produced only by sending one: no scenario action answers either
  (`ScenarioGrammar.theDeclarableActionTypes`). The refusal is a trail row whose `refusal` says what it refused instead
  of naming an object (`RefusalSubject.NoObjectWasNamed`, [Audit trail](../core/README.md#audit-trail)).
- An outbound callback's signature is corrupted or omitted by an account setting: Stripe `webhookSignature`
  (`StripeWebhookSigning.EMISSION_SETTING`) and Azericard `azericard.callback-signature` (`AzericardCallbackSignature`).

## Non-Functional Requirements

- One application container and one PostgreSQL container, nothing else. The root `compose.yaml` starts exactly those
  two and builds the application's image itself, so a machine with only Docker can run it.
- Configuration comes from environment variables and files. Startup fails fast on invalid key or signing configuration.
  A permissive mode is an account setting written at runtime, so it exempts nothing from that check.
- The health endpoint reports database and scheduler readiness.
- The application writes no log lines of its own and sets no MDC: `src/main/java` holds no logger. Provider, test run
  id, account, the id the provider answered with and the scenario id are on the audit trail instead
  (`kernel/audit/AuditRecord.java`). UI actions are audited.
- One mechanism redacts for the screens and the audit trail: a sensitive key's value becomes `[redacted]`
  (`kernel/credentials/Redaction.java`). An audit export carries each row as recorded
  (`kernel/repro/RecordedExchange.java`). A run bundle withholds a secret rather than redacting it, and names the
  withheld field in `secretsItDoesNotCarry` (`kernel/bundle/PortableAccount.java`).
