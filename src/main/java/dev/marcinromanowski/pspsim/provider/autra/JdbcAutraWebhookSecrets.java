package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcAutraWebhookSecrets implements AutraWebhookSecrets {
  private final JdbcClient jdbc;

  JdbcAutraWebhookSecrets(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<String> find(TestRunId run, String accountId) {
    return jdbc.sql(
            "select secret from autra_tenant_webhook_secret where test_run_id = ? and account_id = ?")
        .params(run.value(), accountId)
        .query(String.class)
        .optional();
  }

  @Override
  public void save(TestRunId run, String accountId, String secret) {
    jdbc.sql(
            """
        insert into autra_tenant_webhook_secret (test_run_id, account_id, secret) values (?, ?, ?)
        on conflict (test_run_id, account_id) do update set secret = excluded.secret
        """)
        .params(run.value(), accountId, secret)
        .update();
  }

  @Override
  public int clear(TestRunId run) {
    return jdbc.sql("delete from autra_tenant_webhook_secret where test_run_id = ?")
        .param(run.value())
        .update();
  }

  @Override
  public int clearAll() {
    return jdbc.sql("delete from autra_tenant_webhook_secret").update();
  }
}
