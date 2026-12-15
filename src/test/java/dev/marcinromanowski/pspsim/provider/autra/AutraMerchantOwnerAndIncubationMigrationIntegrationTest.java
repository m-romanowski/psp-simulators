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

class AutraMerchantOwnerAndIncubationMigrationIntegrationTest extends PostgresBackedTest {
  private static final String SCHEMA = "autra_before_banking_owner_and_incubation";
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stored_accounts_name_no_owner_and_incubate_nothing_and_an_owner_needs_a_banking_account() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("109").migrate();
    jdbc.update(
        "insert into "
            + SCHEMA
            + ".autra_merchant (test_run_id, account_id, client_id, client_secret, document_id,"
            + " oauth_failure, oauth_field_casing, pre_authorization_shape, void_shape,"
            + " authorizer_rejected_message, merchant_not_found_status, sale_decline_status,"
            + " acquirer_transaction_identifier, webhook_secret, banking_account_uuid, tenant_id)"
            + " values ('run', 'acquiring', 'client-a', 'secret-a', '123',"
            + " 'BAD_REQUEST_WITH_ERROR_STRING', 'CAMEL_CASE', 'PUBLISHED_SCHEMA',"
            + " 'PUBLISHED_SCHEMA', '05 - Do not honor', 'NOT_FOUND', 'TWO_HUNDRED_WITH_ERRORS',"
            + " 'REPORTED', null, null, null), ('run', 'banking', 'client-b', 'secret-b', null,"
            + " 'BAD_REQUEST_WITH_ERROR_STRING', 'CAMEL_CASE', 'PUBLISHED_SCHEMA',"
            + " 'PUBLISHED_SCHEMA', '05 - Do not honor', 'NOT_FOUND', 'TWO_HUNDRED_WITH_ERRORS',"
            + " 'REPORTED', null, '550e8400-e29b-41d4-a716-446655440000',"
            + " '016a5e60-651e-471f-9dcb-5a32ad0a53c4')");

    flyway("110").migrate();

    assertThat(
            jdbc.queryForList(
                "select account_id || ' ' || coalesce(owner_id, '-') || ' '"
                    + " || cardinality(incubating) || ' ' || coalesce(document_id, '-') from "
                    + SCHEMA
                    + ".autra_merchant order by account_id",
                String.class))
        .containsExactly("acquiring - 0 123", "banking - 0 -");
    jdbc.update(
        "update "
            + SCHEMA
            + ".autra_merchant set owner_id = 'owner-1', incubating ="
            + " '{REVERSAL_CORRELATION,REVERSAL_EVENT_FILTER}' where account_id = 'banking'");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_merchant set owner_id = 'owner-2' where account_id = 'acquiring'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_merchant set incubating = '{REVERSAL_CORRELATION}' where"
                        + " account_id = 'acquiring'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_merchant set incubating = '{PIX_AUTOMATICO}' where account_id"
                        + " = 'banking'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update "
                        + SCHEMA
                        + ".autra_merchant set incubating = null where account_id = 'banking'"))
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
