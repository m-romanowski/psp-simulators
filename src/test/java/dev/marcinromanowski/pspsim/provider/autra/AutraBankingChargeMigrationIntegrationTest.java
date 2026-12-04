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

class AutraBankingChargeMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_banking_charge";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void migration_keeps_history_and_allows_scoped_charge_ids_longer_than_64_characters() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("100").migrate();
    jdbc.update(
        """
        insert into autra_before_banking_charge.autra_keyed_exchange
            (test_run_id, account_id, key_name, key_value, seq, operation, fingerprint, verdict,
             state_changed, at, provider_object_id)
        values ('migration-run', 'owner', 'orderId', 'key', 0, 'preAuth', 'fp',
                'FIRST_REQUEST', true, '2026-12-04T10:00:00Z', 'old-id')
        """);
    var before = jdbc.queryForList("select * from " + SCHEMA + ".autra_keyed_exchange");
    flyway("101").migrate();
    assertThat(jdbc.queryForList("select * from " + SCHEMA + ".autra_keyed_exchange"))
        .isEqualTo(before);
    String address = "pix-banking:charge:" + "a".repeat(150);
    jdbc.update(
        "update "
            + SCHEMA
            + ".autra_keyed_exchange set provider_object_id = ?, verdict = 'TRUE_IDEMPOTENT_REPLAY'",
        address);
    assertThat(
            jdbc.queryForObject(
                "select provider_object_id from " + SCHEMA + ".autra_keyed_exchange", String.class))
        .isEqualTo(address);
    jdbc.update("update " + SCHEMA + ".autra_keyed_exchange set verdict = 'CONFLICTING_PAYLOAD'");
    assertThat(jdbc.queryForList("select * from " + SCHEMA + ".autra_banking_pix_charge"))
        .isEmpty();
  }

  @Test
  void delivery_fault_migration_keeps_legacy_history_and_requires_both_fault_fields() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("101").migrate();
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_keyed_exchange (test_run_id, account_id, key_name, key_value, seq, operation, fingerprint, verdict, state_changed, at) values ('migration-run', 'owner', 'orderId', 'key', 0, 'preAuth', 'fp', 'FIRST_REQUEST', true, '2026-12-04T10:00:00Z')");
    flyway("102").migrate();
    assertThat(
            jdbc.queryForMap(
                "select key_value, fault_kind, fault_placement from "
                    + SCHEMA
                    + ".autra_keyed_exchange"))
        .containsEntry("key_value", "key")
        .containsEntry("fault_kind", null)
        .containsEntry("fault_placement", null);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update " + SCHEMA + ".autra_keyed_exchange set fault_kind = 'SERVER_ERROR'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(
            jdbc.update(
                "update "
                    + SCHEMA
                    + ".autra_keyed_exchange set fault_kind = 'SERVER_ERROR', fault_placement = 'AFTER_THE_OPERATION'"))
        .isEqualTo(1);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update " + SCHEMA + ".autra_keyed_exchange set fault_kind = 'UNSUPPORTED'"))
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
