package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraBankingReversalMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_banking_reversal";
  private static final String CONTROL = "pix-banking:charge:b3duZXI:YmFuaw:Y2hhcmdl";
  private static final String UNPAID = "pix-banking:charge:b3duZXI:YmFuaw:dW5wYWlk";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void paid_charges_of_the_receipt_slice_keep_their_rows_and_accept_constrained_reversals() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("103").migrate();
    seedCharge("charge", CONTROL, "TXIDTXIDTXIDTXIDTXIDTXIDTX");
    seedCharge("unpaid", UNPAID, "UNPAIDUNPAIDUNPAIDUNPAIDUN");
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_receipt (test_run_id, control_id, end_to_end, paid_at, event_id,"
            + " tenant_id, payer, receipt_origin) values ('run', ?, 'E00000000202612041000ABCDEFABCDE',"
            + " '2026-12-04T10:00:00Z', '0193e6f0-0000-7000-8000-000000000001', 'tenant', '{}',"
            + " 'CONTROL_API')",
        CONTROL);
    var charges = jdbc.queryForList("select * from " + SCHEMA + ".autra_banking_pix_charge");
    var receipts = jdbc.queryForList("select * from " + SCHEMA + ".autra_banking_pix_receipt");
    flyway("104").migrate();
    assertThat(jdbc.queryForList("select * from " + SCHEMA + ".autra_banking_pix_charge"))
        .isEqualTo(charges);
    assertThat(jdbc.queryForList("select * from " + SCHEMA + ".autra_banking_pix_receipt"))
        .isEqualTo(receipts);

    assertThat(reversal("r1", "owner", "bank", CONTROL, "key-1", "20.00", "COMPLETED", null))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select amount::text from " + SCHEMA + ".autra_banking_pix_reversal", String.class))
        .isEqualTo("20.00");
    for (Runnable refused :
        new Runnable[] {
          () -> reversal("r2", "owner", "bank", CONTROL, "key-1", "1", "COMPLETED", null),
          () -> reversal("r3", "owner", "bank", CONTROL, "key-3", "0", "COMPLETED", null),
          () -> reversal("r4", "owner", "bank", CONTROL, " ", "1", "COMPLETED", null),
          () -> reversal("r5", "owner", "bank", UNPAID, "key-5", "1", "COMPLETED", null),
          () -> reversal("r6", "other", "bank", CONTROL, "key-6", "1", "COMPLETED", null),
          () -> reversal("r7", "owner", "bank", CONTROL, "key-7", "1", "FAILED", null),
          () -> reversal("r8", "owner", "bank", CONTROL, "key-8", "1", "COMPLETED", "error"),
          () -> reversal("r9", "owner", "bank", CONTROL, "key-9", "1", "SETTLED", null)
        }) {
      assertThatThrownBy(refused::run).isInstanceOf(DataIntegrityViolationException.class);
    }
    assertThat(reversal("r10", "owner", "bank", CONTROL, "key-10", "1", "FAILED", "AM04"))
        .isEqualTo(1);
    jdbc.update("delete from " + SCHEMA + ".autra_banking_pix_charge where id = 'charge'");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from " + SCHEMA + ".autra_banking_pix_reversal", Integer.class))
        .isZero();
  }

  private void seedCharge(String id, String control, String txId) {
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_charge (test_run_id, account_id, banking_account_uuid, id,"
            + " control_id, tx_id, pix_key, amount, expiration_seconds, created_at, expires_at,"
            + " qr_code, fingerprint, original_response, origin) values ('run', 'owner', 'bank', ?,"
            + " ?, ?, 'key', '20.00', 60, '2026-12-04T10:00:00Z', '2026-12-04T10:01:00Z', 'qr',"
            + " 'fp', '{}', 'PROVIDER_API')",
        id,
        control,
        txId);
  }

  private int reversal(
      String id,
      String owner,
      String account,
      String original,
      String businessKey,
      String amount,
      String landsAs,
      @Nullable String lastError) {
    return jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_banking_pix_reversal (test_run_id, account_id, banking_account_uuid, id,"
            + " control_id, original_control_id, business_key, amount, reason, created_at,"
            + " lands_at, lands_as, last_error, fingerprint, original_response, origin) values"
            + " ('run', ?, ?, ?, ?, ?, ?, ?::numeric, 'REFUND', '2026-12-04T10:00:00Z',"
            + " '2026-12-04T10:00:00Z', ?, ?, 'fp', '{}', 'PROVIDER_API')",
        owner,
        account,
        id,
        "reversal-" + id,
        original,
        businessKey,
        amount,
        landsAs,
        lastError);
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
