package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraBankingReversalReplayMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_reversal_replays_current_state";
  private static final String CONTROL = "pix-banking:charge:b3duZXI:YmFuaw:Y2hhcmdl";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stored_reversals_keep_every_value_but_the_replay_bytes_and_fingerprint_they_no_longer_use() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("106").migrate();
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
            + " created_at, lands_at, lands_as, last_error, released_at, fingerprint,"
            + " original_response, origin) values ('run', 'owner', 'bank', 'accepted',"
            + " 'reversal-accepted', ?, 'key-1', 5.50, 'REFUND', 'd', '2026-12-04T10:00:00Z',"
            + " '2026-12-04T10:00:00Z', 'COMPLETED', null, null, 'fp-1', '{\"status\":\"ACCEPTED\"}',"
            + " 'PROVIDER_API'), ('run', 'owner', 'bank', 'rejected', 'reversal-rejected', ?,"
            + " 'key-2', 20.01, 'MED_FRAUD', null, '2026-12-04T10:00:01Z', '2026-12-04T10:00:01Z',"
            + " 'FAILED', 'The reversals of the original Pix would exceed its amount.',"
            + " '2026-12-04T10:00:01Z', 'fp-2', '{\"errors\":[]}', 'UI')",
        CONTROL,
        CONTROL);

    flyway("107").migrate();

    assertThat(
            jdbc.queryForList(
                "select column_name from information_schema.columns where table_schema = ? and"
                    + " table_name = 'autra_banking_pix_reversal' and column_name in"
                    + " ('fingerprint', 'original_response')",
                String.class,
                SCHEMA))
        .isEmpty();
    List<Map<String, Object>> kept =
        jdbc.queryForList(
            "select id || ' ' || business_key || ' ' || amount::text || ' ' || reason || ' '"
                + " || coalesce(description, '-') || ' ' || lands_as || ' '"
                + " || coalesce(last_error, '-') || ' ' || (released_at is not null) || ' '"
                + " || origin as kept from "
                + SCHEMA
                + ".autra_banking_pix_reversal order by id");
    assertThat(kept)
        .extracting(row -> row.get("kept"))
        .containsExactly(
            "accepted key-1 5.50 REFUND d COMPLETED - false PROVIDER_API",
            "rejected key-2 20.01 MED_FRAUD - FAILED The reversals of the original Pix would"
                + " exceed its amount. true UI");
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
