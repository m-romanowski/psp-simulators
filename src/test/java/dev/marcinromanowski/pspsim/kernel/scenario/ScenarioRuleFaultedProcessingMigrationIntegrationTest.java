package dev.marcinromanowski.pspsim.kernel.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class ScenarioRuleFaultedProcessingMigrationIntegrationTest extends PostgresBackedTest {

  private static final String SCHEMA = "before_a_processing_answer_could_be_faulted";

  private static final String RUN = "before-a-processing-answer-could-be-faulted";

  private static final String CONSTRAINT = "simulator_scenario_rule_action_shape";

  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @BeforeEach
  void migrateOverRulesWhoseProcessingAnswersWereNeverFaulted() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway(MigrationVersion.fromVersion("111")).migrate();
    rule("scn_in_flight", "POST /v1/payment_intents", "PROCESSING_THEN_TERMINAL", null, null, null);
    rule(
        "scn_in_flight_to_fail",
        "POST /v1/payment_intents",
        "PROCESSING_THEN_TERMINAL",
        "x",
        null,
        null);
    rule("scn_lost", null, "TRANSPORT_FAULT", null, "SERVER_ERROR", 502);
    rule("scn_success", null, "FIXED_SUCCESS", null, null, null);
    flyway(MigrationVersion.LATEST).migrate();
  }

  @Test
  void every_rule_written_before_a_processing_answer_could_be_faulted_survives_unfaulted() {
    assertThat(
            jdbc.queryForList(
                "select scenario_id || ' ' || coalesce(action_fault, '-') || ' '"
                    + " || coalesce(action_settles_after_ms::text, '-') from "
                    + SCHEMA
                    + ".simulator_scenario_rule order by scenario_id",
                String.class))
        .containsExactly(
            "scn_in_flight - 30000",
            "scn_in_flight_to_fail - 30000",
            "scn_lost SERVER_ERROR -",
            "scn_success - -");
  }

  @Test
  void the_migrated_table_admits_a_processing_state_whose_answer_a_fault_damages() {
    faulted("scn_lost_in_flight", "POST /v1/payment_intents", "SERVER_ERROR", 503, null);
    faulted("scn_late_in_flight", "POST /v1/payment_intents", "DELAYED_RESPONSE", null, 250L);
    faulted("scn_cut_in_flight", "POST /v1/payment_intents", "TRUNCATED_BODY", null, null);

    assertThat(
            jdbc.queryForList(
                "select scenario_id from "
                    + SCHEMA
                    + ".simulator_scenario_rule where action_fault is not null and"
                    + " action_type = 'PROCESSING_THEN_TERMINAL' order by scenario_id",
                String.class))
        .containsExactly("scn_cut_in_flight", "scn_late_in_flight", "scn_lost_in_flight");
  }

  @Test
  void the_migrated_table_still_refuses_a_faulted_processing_state_missing_what_its_fault_needs() {
    for (Runnable refused :
        List.<Runnable>of(
            () -> faulted("scn_no_operation", null, "SERVER_ERROR", 503, null),
            () -> faulted("scn_no_status", "POST /v1/payment_intents", "SERVER_ERROR", null, null),
            () ->
                faulted("scn_no_delay", "POST /v1/payment_intents", "DELAYED_RESPONSE", null, null),
            () -> faulted("scn_not_5xx", "POST /v1/payment_intents", "SERVER_ERROR", 404, null),
            () -> faulted("scn_unknown", "POST /v1/payment_intents", "LOST", null, null))) {
      assertThatThrownBy(refused::run)
          .isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining(CONSTRAINT);
    }
  }

  private void faulted(
      String scenarioId, String operation, String fault, Integer httpStatus, Long delayMs) {
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".simulator_scenario_rule (scenario_id, provider, test_run_id, priority,"
            + " match_header, match_operation, action_type, action_fault, action_http_status,"
            + " action_delay_ms, action_settles_after_ms, created_at) values (?, 'stripe', ?, 0,"
            + " '{}', ?, 'PROCESSING_THEN_TERMINAL', ?, ?, ?, 30000,"
            + " timestamptz '2026-12-15T12:00:00Z')",
        scenarioId,
        RUN,
        operation,
        fault,
        httpStatus,
        delayMs);
  }

  private void rule(
      String scenarioId,
      String operation,
      String actionType,
      String providerCode,
      String fault,
      Integer httpStatus) {
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".simulator_scenario_rule (scenario_id, provider, test_run_id, priority,"
            + " match_header, match_operation, action_type, action_provider_code, action_fault,"
            + " action_http_status, action_settles_after_ms, created_at) values (?, 'stripe', ?,"
            + " 0, '{}', ?, ?, ?, ?, ?, ?, timestamptz '2026-12-15T12:00:00Z')",
        scenarioId,
        RUN,
        operation,
        actionType,
        providerCode,
        fault,
        httpStatus,
        "PROCESSING_THEN_TERMINAL".equals(actionType) ? 30000L : null);
  }

  private Flyway flyway(MigrationVersion target) {
    return Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .schemas(SCHEMA)
        .target(target)
        .load();
  }
}
