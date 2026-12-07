package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.audit.AuditDirection;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.audit.DeliveredResponse;
import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.credentials.Redaction;
import dev.marcinromanowski.pspsim.kernel.fault.DeliveredHeaders;
import dev.marcinromanowski.pspsim.kernel.fault.FaultedDelivery;
import dev.marcinromanowski.pspsim.kernel.fault.RenderedResponse;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunCandidates;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunResolution;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunResolutionRule;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRuns;
import dev.marcinromanowski.pspsim.kernel.testrun.WhereAPayerPageIsRecorded;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiResponse;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

final class AutraApiExecution {

  private static final int AUDIT_ID_LENGTH = 24;

  private final AutraMerchants merchants;
  private final AutraSessions sessions;
  private final TestRuns testRuns;
  private final AuditTrail audit;
  private final SimulatorClock clock;
  private final IdGenerator ids;
  private final TestRunId defaultTestRun;
  private final IssueAccessToken issueAccessToken;

  AutraApiExecution(
      AutraMerchants merchants,
      AutraSessions sessions,
      TestRuns testRuns,
      AuditTrail audit,
      SimulatorClock clock,
      IdGenerator ids,
      TestRunId defaultTestRun,
      IssueAccessToken issueAccessToken) {
    this.merchants = merchants;
    this.sessions = sessions;
    this.testRuns = testRuns;
    this.audit = audit;
    this.clock = clock;
    this.ids = ids;
    this.defaultTestRun = defaultTestRun;
    this.issueAccessToken = issueAccessToken;
  }

  AutraApiResponse token(AutraApiCall call) {
    String clientId = IssueAccessToken.clientIdIn(call).orElse("");
    List<AutraMerchant> byCredential = merchants.byClientId(clientId);
    TestRunResolution resolution = resolve(call, testRunsOf(byCredential));
    Instant now = clock.now(resolution.testRunId());
    AutraMerchant candidate = within(resolution, byCredential);
    String account = theAccountOf(candidate);
    recordInbound(call, resolution.testRunId(), resolution.rule(), account, now);
    AutraOperationResult result =
        issueAccessToken.handle(call, resolution.testRunId(), candidate, now);
    return delivered(
        call,
        resolution.testRunId(),
        resolution.rule(),
        account,
        now,
        result,
        renderedBody(result.body()));
  }

  AutraApiResponse authenticated(
      AutraApiCall call,
      Supplier<AutraOperationResult> credentialRefusal,
      BiFunction<AutraMerchant, AutraCallContext, AutraOperationResult> operation) {
    Optional<AutraAccessToken> bearer = theBearerOf(call);
    TestRunResolution resolution =
        resolve(call, bearer.map(token -> List.of(token.testRunId())).orElseGet(List::of));
    Instant now = clock.now(resolution.testRunId());
    Optional<AutraMerchant> merchant =
        bearer
            .filter(token -> !token.hasExpiredBy(now))
            .filter(token -> token.testRunId().equals(resolution.testRunId()))
            .flatMap(token -> merchants.find(token.testRunId(), token.accountId()));
    String account = merchant.map(AutraMerchant::accountId).orElse(null);
    recordInbound(call, resolution.testRunId(), resolution.rule(), account, now);
    AutraOperationResult result =
        merchant.isEmpty()
            ? credentialRefusal.get()
            : operation.apply(
                merchant.get(),
                new AutraCallContext(
                    resolution.testRunId(),
                    merchant.get().accountId(),
                    now,
                    ObjectOrigin.PROVIDER_API));
    return delivered(
        call,
        resolution.testRunId(),
        resolution.rule(),
        account,
        now,
        result,
        renderedBody(result.body()));
  }

  private Optional<AutraAccessToken> theBearerOf(AutraApiCall call) {
    return call.header(AutraFields.AUTHORIZATION)
        .filter(sent -> sent.startsWith(AutraFields.BEARER))
        .map(sent -> sent.substring(AutraFields.BEARER.length()))
        .flatMap(sessions::accessToken);
  }

  AutraApiResponse payer(
      AutraApiCall call,
      WhereAPayerPageIsRecorded where,
      String accountId,
      Supplier<AutraOperationResult> operation,
      Function<AutraOperationResult, RenderedResponse> page) {
    TestRunId run = where.testRunId();
    Instant now = clock.now(run);
    recordInbound(call, run, where.rule(), accountId, now);
    AutraOperationResult result = operation.get();
    return delivered(call, run, where.rule(), accountId, now, result, page.apply(result));
  }

  static RenderedResponse renderedBody(AutraBody body) {
    return new RenderedResponse(
        body.httpStatus(), String.valueOf(body.contentType()), body.bytes());
  }

  private AutraApiResponse delivered(
      AutraApiCall call,
      TestRunId run,
      @Nullable TestRunResolutionRule rule,
      @Nullable String accountId,
      Instant now,
      AutraOperationResult result,
      RenderedResponse rendered) {
    FaultedDelivery delivery = deliveryOf(result, rendered);
    recordOutbound(call, run, rule, accountId, now, result, delivery);
    return new AutraApiResponse(run, delivery, result.outcome(), result.providerObjectId());
  }

  private static FaultedDelivery deliveryOf(
      AutraOperationResult result, RenderedResponse rendered) {
    FaultedDelivery insteadOfTheOperation = result.insteadOfTheOperation();
    if (insteadOfTheOperation != null) {
      return insteadOfTheOperation;
    }
    TransportFault fault = result.fault();
    return fault == null ? rendered.asDelivered() : fault.applyTo(rendered);
  }

  private TestRunResolution resolve(AutraApiCall call, List<TestRunId> byCredential) {
    List<TestRunCandidates> evaluated = new ArrayList<>();
    evaluated.add(TestRunHeader.in(call.headers(), testRuns::exists));
    evaluated.add(call.route().candidatesFor(AutraIdentity.AUTRA));
    evaluated.add(TestRunCandidates.of(TestRunResolutionRule.ACCOUNT_CREDENTIALS, byCredential));
    return TestRunResolution.of(evaluated, defaultTestRun);
  }

  private static List<TestRunId> testRunsOf(List<AutraMerchant> matches) {
    return matches.stream().map(AutraMerchant::testRunId).toList();
  }

  private static @Nullable AutraMerchant within(
      TestRunResolution resolution, List<AutraMerchant> matches) {
    Optional<TestRunId> resolved = resolution.resolvedTestRun();
    if (resolved.isEmpty()) {
      return null;
    }
    return matches.stream()
        .filter(merchant -> merchant.testRunId().equals(resolved.get()))
        .findFirst()
        .orElse(null);
  }

  private static @Nullable String theAccountOf(@Nullable AutraMerchant merchant) {
    return Optional.ofNullable(merchant).map(AutraMerchant::accountId).orElse(null);
  }

  private void recordInbound(
      AutraApiCall call,
      TestRunId run,
      @Nullable TestRunResolutionRule rule,
      @Nullable String accountId,
      Instant now) {
    audit.record(
        new AuditRecord(
            auditId(),
            run,
            rule,
            AutraIdentity.AUTRA,
            accountId,
            ObjectOrigin.PROVIDER_API,
            AuditDirection.INBOUND_REQUEST,
            null,
            call.method(),
            call.path(),
            null,
            null,
            null,
            null,
            1,
            now,
            Redaction.redact(call.headers(), AutraFields.SENSITIVE_HEADERS),
            Redaction.redact(theRequestFieldsOf(call), AutraFields.SENSITIVE_REQUEST_FIELDS),
            null));
  }

  static Map<String, List<String>> theRequestFieldsOf(AutraApiCall call) {
    return call.body().map(AutraJson::flatten).orElseGet(Map::of);
  }

  private void recordOutbound(
      AutraApiCall call,
      TestRunId run,
      @Nullable TestRunResolutionRule rule,
      @Nullable String accountId,
      Instant now,
      AutraOperationResult result,
      FaultedDelivery delivery) {
    audit.record(
        new AuditRecord(
            auditId(),
            run,
            rule,
            AutraIdentity.AUTRA,
            accountId,
            ObjectOrigin.PROVIDER_API,
            AuditDirection.OUTBOUND_RESPONSE,
            result.outcome(),
            call.method(),
            call.path(),
            delivery.httpStatus(),
            result.providerObjectId(),
            result.refusal(),
            result.scenarioId(),
            1,
            now,
            DeliveredHeaders.of(delivery),
            Redaction.redact(result.body().fields(), AutraFields.SENSITIVE_RESPONSE_FIELDS),
            new DeliveredResponse(
                delivery.fault(),
                delivery.declaredContentLength(),
                delivery.writtenBodyBytes(),
                delivery.delay())));
  }

  private String auditId() {
    return "aud_" + ids.hex(AUDIT_ID_LENGTH);
  }
}
