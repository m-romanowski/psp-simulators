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

class AutraBankingReversalReadsBeforeLandingMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_reversal_reads_before_landing";
  private static final String CONTROL = "pix-banking:charge:b3duZXI:YmFuaw:Y2hhcmdl";
  private static final String UNCONFIRMED =
      "autra_banking_pix_reversal_reads_failed_only_while_unconfirmed";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stored_reversals_read_accepted_before_landing_and_only_a_later_completion_may_read_failed() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("112").migrate();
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
            + " description, created_at, lands_at, lands_as, last_error, answered_completed,"
            + " released_at, origin) values ('run', 'owner', 'bank', 'accepted',"
            + " 'reversal-accepted', ?, 'key-1', 'E00000000202612041000AAAAAAAAAAA', 5.50,"
            + " 'REFUND', 'd', '2026-12-04T10:00:00Z', '2026-12-04T10:00:00Z', 'COMPLETED', null,"
            + " true, null, 'PROVIDER_API'), ('run', 'owner', 'bank', 'settling',"
            + " 'reversal-settling', ?, 'key-2', 'E00000000202612041000BBBBBBBBBBB', 1.00,"
            + " 'REFUND', null, '2026-12-04T10:00:00Z', '2026-12-04T10:00:30Z', 'COMPLETED', null,"
            + " false, null, 'PROVIDER_API'), ('run', 'owner', 'bank', 'declining',"
            + " 'reversal-declining', ?, 'key-3', 'E00000000202612041000CCCCCCCCCCC', 1.00,"
            + " 'REFUND', null, '2026-12-04T10:00:00Z', '2026-12-04T10:00:30Z', 'FAILED', 'AM04',"
            + " false, null, 'PROVIDER_API')",
        CONTROL,
        CONTROL,
        CONTROL);

    flyway("113").migrate();

    assertThat(
            jdbc.queryForList(
                "select id || ' ' || reads_before_landing from "
                    + SCHEMA
                    + ".autra_banking_pix_reversal order by id",
                String.class))
        .containsExactly("accepted ACCEPTED", "declining ACCEPTED", "settling ACCEPTED");
    for (String refused : new String[] {"accepted", "declining"}) {
      assertThatThrownBy(() -> readsFailed(refused))
          .as(refused)
          .isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining(UNCONFIRMED);
    }
    assertThat(readsFailed("settling")).isEqualTo(1);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_banking_pix_reversal set reads_before_landing = 'COMPLETED'"
                        + " where id = 'settling'"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("autra_banking_pix_reversal_reads_before_landing_known");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "insert into "
                        + SCHEMA
                        + ".autra_banking_pix_reversal (test_run_id, account_id,"
                        + " banking_account_uuid, id, control_id, original_control_id,"
                        + " business_key, end_to_end, amount, reason, created_at, lands_at,"
                        + " lands_as, answered_completed, origin) values ('run', 'owner', 'bank',"
                        + " 'unsaid', 'reversal-unsaid', ?, 'key-4',"
                        + " 'E00000000202612041000DDDDDDDDDDD', 1.00, 'REFUND',"
                        + " '2026-12-04T10:00:00Z', '2026-12-04T10:00:00Z', 'COMPLETED', false,"
                        + " 'PROVIDER_API')",
                    CONTROL))
        .as("the column has no default, so every insert states what it reads before landing")
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("reads_before_landing");
  }

  private int readsFailed(String id) {
    return jdbc.update(
        "update "
            + SCHEMA
            + ".autra_banking_pix_reversal set reads_before_landing = 'FAILED' where id = ?",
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
