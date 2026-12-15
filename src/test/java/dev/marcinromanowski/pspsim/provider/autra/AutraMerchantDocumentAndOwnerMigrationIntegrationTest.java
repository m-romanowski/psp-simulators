package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraMerchantDocumentAndOwnerMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_document_and_banking_owner";
  private static final String COLUMNS =
      " (test_run_id, account_id, client_id, client_secret, document_id, oauth_failure,"
          + " oauth_field_casing, pre_authorization_shape, void_shape,"
          + " authorizer_rejected_message, merchant_not_found_status, sale_decline_status,"
          + " acquirer_transaction_identifier, webhook_secret, banking_account_uuid, tenant_id,"
          + " owner_id, incubating) values ";
  private static final String SETTINGS =
      "'BAD_REQUEST_WITH_ERROR_STRING', 'CAMEL_CASE', 'PUBLISHED_SCHEMA', 'PUBLISHED_SCHEMA',"
          + " '05 - Do not honor', 'NOT_FOUND', 'TWO_HUNDRED_WITH_ERRORS', 'REPORTED', null";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stored_accounts_keep_their_shape_and_a_banking_account_needs_a_document_and_an_owner() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("115").migrate();
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_merchant"
            + COLUMNS
            + "('run', 'acquiring', 'client-a', 'secret-a', '123', "
            + SETTINGS
            + ", null, null, null, '{}'), ('run', 'banking', 'client-b', 'secret-b', '456', "
            + SETTINGS
            + ", '550e8400-e29b-41d4-a716-446655440000', '016a5e60-651e-471f-9dcb-5a32ad0a53c4',"
            + " 'owner-1', '{}')");

    flyway("116").migrate();

    assertThat(
            jdbc.queryForList(
                "select account_id || ' ' || document_id || ' ' || coalesce(owner_id, '-') from "
                    + SCHEMA
                    + ".autra_merchant order by account_id",
                String.class))
        .containsExactly("acquiring 123 -", "banking 456 owner-1");
    for (String refused :
        new String[] {
          "owner_id = null where account_id = 'banking'",
          "document_id = null where account_id = 'banking'",
          "document_id = null where account_id = 'acquiring'",
          "owner_id = 'owner-2' where account_id = 'acquiring'"
        }) {
      assertThatThrownBy(() -> jdbc.update("update " + SCHEMA + ".autra_merchant set " + refused))
          .as(refused)
          .isInstanceOf(DataIntegrityViolationException.class);
    }
  }

  @Test
  void a_stored_banking_account_without_a_document_or_an_owner_stops_the_migration() {
    for (String[] values : new String[][] {{"null", "'owner-1'"}, {"'456'", "null"}}) {
      jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
      flyway("115").migrate();
      jdbc.update(
          "insert into "
              + SCHEMA
              + ".autra_merchant"
              + COLUMNS
              + "('run', 'banking', 'client-b', 'secret-b', "
              + values[0]
              + ", "
              + SETTINGS
              + ", '550e8400-e29b-41d4-a716-446655440000',"
              + " '016a5e60-651e-471f-9dcb-5a32ad0a53c4', "
              + values[1]
              + ", '{}')");

      assertThatThrownBy(() -> flyway("116").migrate())
          .as(String.join(", ", values))
          .isInstanceOf(FlywayException.class);
    }
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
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
