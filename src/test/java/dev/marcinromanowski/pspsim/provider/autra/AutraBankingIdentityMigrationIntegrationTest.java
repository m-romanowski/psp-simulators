package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraBankingIdentityMigrationIntegrationTest extends PostgresBackedTest {

  private static final String SCHEMA = "autra_before_banking_identity";

  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void
      existing_acquiring_accounts_keep_their_documents_and_receive_no_synthetic_banking_identity() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    flyway("96").migrate();
    jdbc.update(
        """
        insert into autra_before_banking_identity.autra_merchant
            (test_run_id, account_id, client_id, client_secret, document_id,
             oauth_failure, oauth_field_casing, pre_authorization_shape, void_shape,
             authorizer_rejected_message, merchant_not_found_status, sale_decline_status,
             acquirer_transaction_identifier, webhook_secret)
        values ('migration-run', 'merchant', 'synthetic-client', 'synthetic-secret', '12345678000190',
                'BAD_REQUEST_WITH_ERROR_STRING', 'CAMEL_CASE', 'PUBLISHED_SCHEMA', 'PUBLISHED_SCHEMA',
                '05 - Do not honor', 'NOT_FOUND', 'TWO_HUNDRED_WITH_ERRORS', 'REPORTED',
                'a-synthetic-webhook-secret-for-migration')
        """);

    flyway("97").migrate();

    assertThat(
            jdbc.queryForMap(
                "select account_id, document_id, banking_account_uuid, tenant_id, webhook_secret from "
                    + SCHEMA
                    + ".autra_merchant"))
        .containsEntry("account_id", "merchant")
        .containsEntry("document_id", "12345678000190")
        .containsEntry("banking_account_uuid", null)
        .containsEntry("tenant_id", null)
        .containsEntry("webhook_secret", "a-synthetic-webhook-secret-for-migration");
    assertThat(
            jdbc.queryForList(
                "select indexname from pg_indexes where schemaname = ? and tablename = 'autra_merchant'",
                String.class,
                SCHEMA))
        .containsAll(
            List.of(
                "autra_merchant_by_document_id",
                "autra_merchant_by_banking_account",
                "autra_merchant_by_tenant"));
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
