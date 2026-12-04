package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraKeyedScopeMigrationIntegrationTest extends PostgresBackedTest {

  private static final String SCHEMA = "autra_before_key_scope";

  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void old_history_keeps_its_sequences_and_arrival_while_new_scopes_have_separate_primary_keys() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("99").migrate();
    jdbc.update(
        """
        insert into autra_before_key_scope.autra_keyed_exchange
            (test_run_id, account_id, key_name, key_value, seq, operation, fingerprint,
             verdict, state_changed, at)
        values ('migration-run', 'merchant', 'orderId', 'one-key', 0, 'preAuth', 'fp',
                'FIRST_REQUEST', false, '2026-12-04T10:00:00Z'),
               ('migration-run', 'merchant', 'orderId', 'one-key', 1, 'preAuth', 'fp',
                'REPEAT_ADMITTED', false, '2026-12-04T10:00:01Z')
        """);
    var before =
        jdbc.queryForList(
            "select arrival, seq, verdict from " + SCHEMA + ".autra_keyed_exchange order by seq");

    flyway("100").migrate();

    assertThat(
            jdbc.queryForList(
                "select arrival, seq, verdict from "
                    + SCHEMA
                    + ".autra_keyed_exchange order by seq"))
        .isEqualTo(before);
    assertThat(
            jdbc.queryForList(
                "select scope::text from " + SCHEMA + ".autra_keyed_exchange", String.class))
        .containsExactly("{}", "{}");
    jdbc.update(
        """
        insert into autra_before_key_scope.autra_keyed_exchange
            (test_run_id, account_id, key_name, key_value, scope, seq, operation, fingerprint,
             verdict, state_changed, at)
        values ('migration-run', 'merchant', 'orderId', 'one-key', '{"operation":"immediate"}',
                0, 'preAuth', 'fp', 'FIRST_REQUEST', false, '2026-12-04T10:00:02Z')
        """);
    assertThat(
            jdbc.queryForList(
                "select seq, scope::text as scope from "
                    + SCHEMA
                    + ".autra_keyed_exchange order by arrival"))
        .containsExactly(
            Map.of("seq", 0, "scope", "{}"),
            Map.of("seq", 1, "scope", "{}"),
            Map.of("seq", 0, "scope", "{\"operation\": \"immediate\"}"));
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
