package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraReversalKeyVerdictMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_reversal_key_verdict";
  private static final String REVERSAL_SCOPE =
      "{\"operation\":\"POST /v1/banking/pix/reversals\",\"accountUuid\":\"bank\"}";
  private static final String CHARGE_SCOPE =
      "{\"operation\":\"POST /v1/banking/pix/charges/immediate\",\"accountUuid\":\"bank\"}";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stored_verdicts_stay_as_they_were_and_a_reversal_repeat_can_be_answered_as_it_stands() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("107").migrate();
    List<String> before =
        List.of(
            "FIRST_REQUEST",
            "DUPLICATE_KEY_REFUSAL",
            "REPEAT_ADMITTED",
            "CORRELATED_RETRY",
            "REFUSED_WHILE_THE_KEY_WAS_HELD",
            "TRUE_IDEMPOTENT_REPLAY",
            "CONFLICTING_PAYLOAD");
    for (int seq = 0; seq < before.size(); seq++) {
      insert(REVERSAL_SCOPE, seq, "POST /v1/banking/pix/reversals", before.get(seq));
      insert(CHARGE_SCOPE, seq, "POST /v1/banking/pix/charges/immediate", before.get(seq));
    }
    assertThatThrownBy(
            () ->
                insert(
                    REVERSAL_SCOPE,
                    7,
                    "POST /v1/banking/pix/reversals",
                    "OBJECT_ANSWERED_AS_IT_STANDS"))
        .isInstanceOf(DataIntegrityViolationException.class);

    flyway("108").migrate();

    insert(REVERSAL_SCOPE, 7, "POST /v1/banking/pix/reversals", "OBJECT_ANSWERED_AS_IT_STANDS");
    List<Map<String, Object>> stored =
        jdbc.queryForList(
            "select operation || ' ' || seq || ' ' || verdict as stored from "
                + SCHEMA
                + ".autra_keyed_exchange order by arrival");
    assertThat(stored)
        .extracting(row -> row.get("stored"))
        .containsExactly(
            "POST /v1/banking/pix/reversals 0 FIRST_REQUEST",
            "POST /v1/banking/pix/charges/immediate 0 FIRST_REQUEST",
            "POST /v1/banking/pix/reversals 1 DUPLICATE_KEY_REFUSAL",
            "POST /v1/banking/pix/charges/immediate 1 DUPLICATE_KEY_REFUSAL",
            "POST /v1/banking/pix/reversals 2 REPEAT_ADMITTED",
            "POST /v1/banking/pix/charges/immediate 2 REPEAT_ADMITTED",
            "POST /v1/banking/pix/reversals 3 CORRELATED_RETRY",
            "POST /v1/banking/pix/charges/immediate 3 CORRELATED_RETRY",
            "POST /v1/banking/pix/reversals 4 REFUSED_WHILE_THE_KEY_WAS_HELD",
            "POST /v1/banking/pix/charges/immediate 4 REFUSED_WHILE_THE_KEY_WAS_HELD",
            "POST /v1/banking/pix/reversals 5 TRUE_IDEMPOTENT_REPLAY",
            "POST /v1/banking/pix/charges/immediate 5 TRUE_IDEMPOTENT_REPLAY",
            "POST /v1/banking/pix/reversals 6 CONFLICTING_PAYLOAD",
            "POST /v1/banking/pix/charges/immediate 6 CONFLICTING_PAYLOAD",
            "POST /v1/banking/pix/reversals 7 OBJECT_ANSWERED_AS_IT_STANDS");
    assertThatThrownBy(
            () -> insert(REVERSAL_SCOPE, 8, "POST /v1/banking/pix/reversals", "ANSWERED_SOMEHOW"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void insert(String scope, int seq, String operation, String verdict) {
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_keyed_exchange (test_run_id, account_id, key_name, key_value, scope, seq,"
            + " operation, fingerprint, verdict, http_status, content_type, body, state_changed,"
            + " at) values ('run', 'owner', 'idempotencyKey', 'key-1', ?::jsonb, ?, ?, 'fp', ?,"
            + " 200, 'application/json', '{}', false, '2026-12-04T10:00:00Z')",
        scope,
        seq,
        operation,
        verdict);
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
