package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.AuditDirection;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.fault.RenderedResponse;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunResolutionRule;
import dev.marcinromanowski.pspsim.kernel.testrun.WhereAPayerPageIsRecorded;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraRefusals;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiResponse;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AutraApiExecutionTest {

  private static final TestRunId DEFAULT_RUN = TestRunId.of("autra-execution-default");
  private static final TestRunId RUN = TestRunId.of("autra-execution");
  private static final Instant NOW = Instant.parse("2026-09-22T10:00:00Z");
  private static final String ACCOUNT = "merchant-1";
  private static final String PATH = "/unit/authenticated-operation";

  private final AutraMerchant merchant = AutraDoubles.merchant(RUN, ACCOUNT, "25055662000190");
  private final AutraDoubles.Sessions sessions = new AutraDoubles.Sessions();
  private final AutraDoubles.Audit audit = new AutraDoubles.Audit();
  private final AutraDoubles.Runs runs = new AutraDoubles.Runs(DEFAULT_RUN);
  private final IdGenerator ids = new AutraDoubles.CountingIds();
  private final AutraApiExecution execution =
      new AutraApiExecution(
          new AutraDoubles.Merchants().with(merchant),
          sessions,
          runs,
          audit,
          run -> {
            assertThat(run).isEqualTo(RUN);
            return NOW;
          },
          ids,
          DEFAULT_RUN,
          new IssueAccessToken(sessions, ids));

  @Test
  void an_authenticated_operation_receives_its_run_account_time_and_origin_after_inbound_audit() {
    sessions.mint(
        new AutraAccessToken(
            RUN, "issued-bearer", ACCOUNT, NOW, NOW.plus(AutraAccessToken.PUBLISHED_VALIDITY)));

    AutraApiResponse response =
        execution.authenticated(
            AutraWire.call(PATH, AutraWire.bearer("issued-bearer"), "{}"),
            () -> {
              throw new AssertionError("the issued bearer must authenticate this operation");
            },
            (account, context) -> {
              assertThat(account).isEqualTo(merchant);
              assertThat(context)
                  .isEqualTo(new AutraCallContext(RUN, ACCOUNT, NOW, ObjectOrigin.PROVIDER_API));
              assertThat(audit.all())
                  .extracting(AuditRecord::direction)
                  .containsExactly(AuditDirection.INBOUND_REQUEST);
              return AutraOperationResult.succeeded(
                  "an-object", AutraBody.of(200, AutraJson.object(Map.of())));
            });

    assertThat(response.testRunId()).isEqualTo(RUN);
    assertThat(response.providerObjectId()).isEqualTo("an-object");
    assertThat(audit.all())
        .hasSize(2)
        .allSatisfy(
            record -> {
              assertThat(record.accountId()).isEqualTo(ACCOUNT);
              assertThat(record.testRunId()).isEqualTo(RUN);
              assertThat(record.createdAt()).isEqualTo(NOW);
              assertThat(record.origin()).isEqualTo(ObjectOrigin.PROVIDER_API);
              assertThat(record.resolutionRule())
                  .isEqualTo(TestRunResolutionRule.ACCOUNT_CREDENTIALS);
            });
  }

  @Test
  void
      a_failed_authentication_delivers_and_audits_the_callers_refusal_without_running_the_operation() {
    runs.register(RUN);
    AutraBody refusal =
        AutraBody.of(401, AutraJson.object(Map.of("reason", AutraJson.text("credential-refused"))));

    AutraApiResponse response =
        execution.authenticated(
            AutraWire.call(PATH, Map.of(TestRunHeader.NAME, List.of(RUN.value())), "{}"),
            () -> AutraOperationResult.failed(AutraRefusals.theCredentialWasRefused(), refusal),
            (account, context) -> {
              throw new AssertionError("an unauthenticated operation must never run");
            });

    assertThat(response.httpStatus()).isEqualTo(401);
    assertThat(response.testRunId()).isEqualTo(RUN);
    assertThat(response.outcome()).isEqualTo(ProviderOutcome.FAILURE);
    assertThat(response.body()).isEqualTo(refusal.bytes());
    assertThat(audit.all())
        .extracting(AuditRecord::direction)
        .containsExactly(AuditDirection.INBOUND_REQUEST, AuditDirection.OUTBOUND_RESPONSE);
    assertThat(audit.all())
        .allSatisfy(
            record -> {
              assertThat(record.accountId()).isNull();
              assertThat(record.testRunId()).isEqualTo(RUN);
              assertThat(record.resolutionRule()).isEqualTo(TestRunResolutionRule.TEST_HEADER);
            });
    assertThat(audit.all().getLast().sanitizedBody()).isEqualTo(refusal.fields());
    assertThat(audit.all().getLast().refusal()).isEqualTo(AutraRefusals.theCredentialWasRefused());
  }

  @Test
  void payer_delivery_audits_the_operation_and_serves_the_rendered_page() {
    var result =
        AutraOperationResult.succeeded(
            "banking-charge",
            AutraBody.of(
                200,
                AutraJson.object(
                    Map.of(
                        "status",
                        AutraJson.text("COMPLETED"),
                        "qrCode",
                        AutraJson.text("synthetic-qr")))));
    byte[] page = "payer page".getBytes(StandardCharsets.UTF_8);
    var response =
        execution.payer(
            AutraWire.call("/autra/pix-banking/pay", Map.of(), ""),
            WhereAPayerPageIsRecorded.underItsObject(RUN),
            ACCOUNT,
            () -> {
              assertThat(audit.all())
                  .extracting(AuditRecord::direction)
                  .containsExactly(AuditDirection.INBOUND_REQUEST);
              return result;
            },
            completed -> {
              assertThat(completed).isSameAs(result);
              return new RenderedResponse(200, "text/html; charset=utf-8", page);
            });
    assertThat(response.testRunId()).isEqualTo(RUN);
    assertThat(response.providerObjectId()).isEqualTo("banking-charge");
    assertThat(response.httpStatus()).isEqualTo(200);
    assertThat(response.contentType()).isEqualTo("text/html; charset=utf-8");
    assertThat(response.body()).isEqualTo(page);
    assertThat(response.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(audit.all())
        .hasSize(2)
        .allSatisfy(
            row -> {
              assertThat(row.testRunId()).isEqualTo(RUN);
              assertThat(row.accountId()).isEqualTo(ACCOUNT);
              assertThat(row.createdAt()).isEqualTo(NOW);
              assertThat(row.resolutionRule()).isEqualTo(TestRunResolutionRule.OBJECT_CORRELATION);
              assertThat(row.path()).isEqualTo("/autra/pix-banking/pay");
            });
    assertThat(audit.all().getLast().sanitizedBody())
        .containsEntry("qrCode", List.of("[redacted]"));
  }

  @Test
  void a_payer_request_whose_run_was_not_resolved_is_audited_under_the_unknown_run_with_no_rule() {
    var unresolved =
        new AutraApiExecution(
            new AutraDoubles.Merchants().with(merchant),
            sessions,
            runs,
            audit,
            run -> NOW,
            ids,
            DEFAULT_RUN,
            new IssueAccessToken(sessions, ids));
    var refused =
        AutraOperationResult.failed(
            RefusalSubject.noObjectAnsweredTo("id"),
            AutraBody.of(
                404, AutraJson.object(Map.of("code", AutraJson.text("CHARGE_NOT_FOUND")))));
    var response =
        unresolved.payer(
            AutraWire.call("/autra/pix-banking/pay", Map.of(), ""),
            WhereAPayerPageIsRecorded.underTheRunItNamed("not a run"),
            ACCOUNT,
            () -> refused,
            answered -> AutraApiExecution.renderedBody(answered.body()));
    assertThat(response.testRunId()).isEqualTo(TestRunId.UNKNOWN);
    assertThat(response.httpStatus()).isEqualTo(404);
    assertThat(audit.all())
        .extracting(AuditRecord::direction)
        .containsExactly(AuditDirection.INBOUND_REQUEST, AuditDirection.OUTBOUND_RESPONSE);
    assertThat(audit.all())
        .allSatisfy(
            row -> {
              assertThat(row.testRunId()).isEqualTo(TestRunId.UNKNOWN);
              assertThat(row.resolutionRule()).isNull();
            });
  }
}
