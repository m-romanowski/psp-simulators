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

class AutraBankingReversalEndToEndMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_reversal_end_to_end";
  private static final String CONTROL = "pix-banking:charge:b3duZXI:YmFuaw:Y2hhcmdl";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stored_reversals_get_a_distinct_end_to_end_of_their_creation_minute_that_is_then_required() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("108").migrate();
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
            + " control_id, original_control_id, business_key, amount, reason, description,"
            + " created_at, lands_at, lands_as, last_error, released_at, origin) values ('run',"
            + " 'owner', 'bank', 'accepted', 'reversal-accepted', ?, 'key-1', 5.50, 'REFUND', 'd',"
            + " '2026-12-04T10:00:00Z', '2026-12-04T10:00:00Z', 'COMPLETED', null, null,"
            + " 'PROVIDER_API'), ('run', 'owner', 'bank', 'rejected', 'reversal-rejected', ?,"
            + " 'key-2', 20.01, 'MED_FRAUD', null, '2026-12-04T10:00:59Z', '2026-12-04T10:00:59Z',"
            + " 'FAILED', 'The reversals of the original Pix would exceed its amount.',"
            + " '2026-12-04T10:00:59Z', 'UI')",
        CONTROL,
        CONTROL);

    flyway("109").migrate();

    assertThat(
            jdbc.queryForList(
                "select id || ' ' || end_to_end || ' ' || business_key || ' ' || lands_as || ' '"
                    + " || (released_at is not null) from "
                    + SCHEMA
                    + ".autra_banking_pix_reversal order by id",
                String.class))
        .containsExactly(
            "accepted E00000000202612041000" + "9AF130746C9" + " key-1 COMPLETED false",
            "rejected E00000000202612041000" + "80086DB4CA4" + " key-2 FAILED true");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_banking_pix_reversal set end_to_end = null where id = 'accepted'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_banking_pix_reversal set end_to_end ="
                        + " 'E00000000202612041000"
                        + "9AF130746C9"
                        + "' where id = 'rejected'"))
        .isInstanceOf(DataIntegrityViolationException.class);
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
