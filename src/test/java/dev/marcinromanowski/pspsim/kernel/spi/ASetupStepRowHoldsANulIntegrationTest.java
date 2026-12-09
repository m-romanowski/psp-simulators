package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.audit.ActionTrail;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ASetupStepRowHoldsANulIntegrationTest extends PostgresBackedTest {

  private static final ProviderId PROVIDER = ProviderId.of("autra");

  private static final TestRunId RUN = TestRunId.of("a-setup-step-row-holds-a-nul");

  private static final String CHARACTER_NOT_IN_REPERTOIRE = "22021";

  @Autowired private ActionTrail actions;

  @Autowired private AuditTrail trail;

  @Autowired private JdbcClient jdbc;

  @BeforeEach
  void aRunWhoseTrailHoldsNoRow() {
    trail.clear(PROVIDER, RUN);
  }

  @Test
  void the_step_and_field_names_reach_a_text_column_as_json_and_the_path_as_plain_text() {
    assertThat(typeOf("sanitized_body")).isEqualTo("text");
    assertThat(typeOf("path")).isEqualTo("text");
  }

  @Test
  void a_step_and_a_field_key_holding_a_nul_are_recorded_and_read_back_as_written() {
    LinkedHashMap<String, String> fields = new LinkedHashMap<>();
    fields.put("u\u0000rl", "https://merchant.example/pix");
    actions.record(
        TheTrailRowASetupStepLeaves.of(
            PROVIDER,
            "/ui/accounts/setup",
            new SetupStepRequest(RUN, "merchant-1", "pix\u0000key", fields, ObjectOrigin.UI),
            new SetupStepOutcome.NoSuchStep("no such step"),
            302));

    List<AuditRecord> rows = trail.of(PROVIDER, RUN);
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst().httpStatus()).isEqualTo(404);
    assertThat(rows.getFirst().sanitizedBody())
        .containsEntry("step", List.of("pix\u0000key"))
        .containsEntry("fieldsSupplied", List.of("u\u0000rl"));
    assertThat(storedBodyOf(rows.getFirst().auditId()))
        .contains("\"step\":[\"pix\\u0000key\"]")
        .contains("\"fieldsSupplied\":[\"u\\u0000rl\"]");
  }

  @Test
  void the_path_column_refuses_a_nul_so_a_step_reaches_it_only_through_a_url_the_container_read() {
    assertThatThrownBy(
            () ->
                actions.record(
                    TheTrailRowASetupStepLeaves.ofARequestTurnedAwayBeforeTheProviderWasReached(
                        PROVIDER,
                        RUN,
                        ObjectOrigin.CONTROL_API,
                        "/__simulator/autra/accounts/merchant-1/setup/pix\u0000key",
                        "merchant-1",
                        "pix\u0000key",
                        "why not")))
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class,
            refused -> assertThat(refused.getSQLState()).isEqualTo(CHARACTER_NOT_IN_REPERTOIRE));
    assertThat(trail.of(PROVIDER, RUN)).isEmpty();
  }

  private String typeOf(String column) {
    return jdbc.sql(
            "select data_type from information_schema.columns"
                + " where table_schema = current_schema()"
                + " and table_name = 'simulator_audit_record' and column_name = ?")
        .param(column)
        .query(String.class)
        .single();
  }

  private String storedBodyOf(String auditId) {
    return jdbc.sql("select sanitized_body from simulator_audit_record where audit_id = ?")
        .param(auditId)
        .query(String.class)
        .single();
  }
}
