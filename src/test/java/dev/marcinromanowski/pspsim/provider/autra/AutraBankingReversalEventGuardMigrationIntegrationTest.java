package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraBankingReversalEventGuardMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_reversal_event_guard";
  private static final String CONTROL = "pix-banking:charge:b3duZXI:YmFuaw:Y2hhcmdl";
  private static final String REFUSAL =
      "a Pix Banking reversal its POST answered COMPLETED stores no pix_reversal.completed event";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void after_it_no_write_gives_an_event_to_a_reversal_answered_completed_and_stored_events_stay() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("113").migrate();
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_charge (test_run_id, account_id, banking_account_uuid, id,"
            + " control_id, tx_id, pix_key, amount, expiration_seconds, created_at, expires_at,"
            + " qr_code, fingerprint, original_response, origin) values ('run', 'owner', 'bank',"
            + " 'charge', ?, 'TXIDTXIDTXIDTXIDTXIDTXIDTX', 'key', '20.00', 60,"
            + " '2026-12-04T10:00:00Z', '2026-12-04T10:01:00Z', 'qr', 'fp', '{}', 'PROVIDER_API')",
        CONTROL);
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_receipt (test_run_id, control_id, end_to_end, paid_at, event_id,"
            + " tenant_id, payer, receipt_origin) values ('run', ?, 'E00000000202612041000ABCDEFABCDE',"
            + " '2026-12-04T10:00:00Z', '0193e6f0-0000-7000-8000-000000000001', 'tenant', '{}',"
            + " 'CONTROL_API')",
        CONTROL);
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_reversal (test_run_id, account_id, banking_account_uuid, id,"
            + " control_id, original_control_id, business_key, end_to_end, amount, reason,"
            + " created_at, lands_at, lands_as, reads_before_landing, answered_completed, origin)"
            + " values ('run', 'owner', 'bank', 'answered', 'reversal-answered', ?, 'key-1',"
            + " 'E00000000202612041000AAAAAAAAAAA', 1.00, 'REFUND', '2026-12-04T10:00:00Z',"
            + " '2026-12-04T10:00:00Z', 'COMPLETED', 'ACCEPTED', true, 'PROVIDER_API'), ('run',"
            + " 'owner', 'bank', 'evented', 'reversal-evented', ?, 'key-2',"
            + " 'E00000000202612041000BBBBBBBBBBB', 1.00, 'REFUND', '2026-12-04T10:00:00Z',"
            + " '2026-12-04T10:00:00Z', 'COMPLETED', 'ACCEPTED', false, 'PROVIDER_API'), ('run',"
            + " 'owner', 'bank', 'plain', 'reversal-plain', ?, 'key-3',"
            + " 'E00000000202612041000CCCCCCCCCCC', 1.00, 'REFUND', '2026-12-04T10:00:00Z',"
            + " '2026-12-04T10:00:00Z', 'COMPLETED', 'ACCEPTED', false, 'PROVIDER_API')",
        CONTROL,
        CONTROL,
        CONTROL);
    event("reversal-evented", "0193e6f0-0000-7000-8000-000000000002");

    flyway("114").migrate();

    assertThat(
            jdbc.queryForList(
                "select control_id || ' ' || event_id from "
                    + SCHEMA
                    + ".autra_banking_pix_reversal_event",
                String.class))
        .containsExactly("reversal-evented 0193e6f0-0000-7000-8000-000000000002");
    assertThatThrownBy(() -> event("reversal-answered", "0193e6f0-0000-7000-8000-000000000003"))
        .as("an event for a reversal its POST answered COMPLETED")
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(REFUSAL);
    assertThatThrownBy(() -> answeredCompleted("evented"))
        .as("a reversal holding an event marked as answered COMPLETED")
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(REFUSAL);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_banking_pix_reversal_event set control_id = 'reversal-answered'"
                        + " where control_id = 'reversal-evented'"))
        .as("an event moved onto a reversal its POST answered COMPLETED")
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(REFUSAL);
    assertThat(answeredCompleted("plain")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from " + SCHEMA + ".autra_banking_pix_reversal_event",
                Integer.class))
        .isEqualTo(1);
  }

  private int event(String control, String eventId) {
    return jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_reversal_event (test_run_id, control_id, event_id, occurred_at,"
            + " body) values ('run', ?, ?, '2026-12-04T10:00:00Z', '{}')",
        control,
        eventId);
  }

  private int answeredCompleted(String id) {
    return jdbc.update(
        "update "
            + SCHEMA
            + ".autra_banking_pix_reversal set answered_completed = true where id = ?",
        id);
  }

  private Flyway flyway(String target) {
    return Flyway.configure()
        .dataSource(dataSource)
        .schemas(SCHEMA)
        .defaultSchema(SCHEMA)
        .locations("classpath:db/migration")
        .target(MigrationVersion.fromVersion(target))
        .load();
  }
}
