package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.sql.Array;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcPixSubscriptions implements PixSubscriptions {
  private final JdbcClient jdbc;

  JdbcPixSubscriptions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<PixSubscription> find(TestRunId run, String accountId) {
    return jdbc.sql(
            "select * from autra_banking_pix_subscription where test_run_id = ? and account_id = ?")
        .params(run.value(), accountId)
        .query(
            (rs, row) -> {
              Array types = rs.getArray("event_types");
              try {
                return new PixSubscription(
                    rs.getString("id"),
                    rs.getString("tenant_id"),
                    rs.getString("url"),
                    Arrays.asList((String[]) types.getArray()),
                    rs.getBoolean("enabled"),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at").toInstant());
              } finally {
                types.free();
              }
            })
        .optional();
  }

  @Override
  public void save(TestRunId run, String accountId, PixSubscription s) {
    jdbc.sql(
            """
        insert into autra_banking_pix_subscription
            (test_run_id, account_id, id, tenant_id, url, event_types, enabled, created_at, updated_at)
        values (?, ?, ?, ?, ?, ?, ?, ?, ?)
        on conflict (test_run_id, account_id) do update set
            url = excluded.url, event_types = excluded.event_types,
            enabled = excluded.enabled, updated_at = excluded.updated_at
        """)
        .params(
            run.value(),
            accountId,
            s.id(),
            s.tenantId(),
            s.url(),
            s.eventTypes().toArray(String[]::new),
            s.enabled(),
            s.createdAt().atOffset(ZoneOffset.UTC),
            s.updatedAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public int clear(TestRunId run) {
    return jdbc.sql("delete from autra_banking_pix_subscription where test_run_id = ?")
        .param(run.value())
        .update();
  }

  @Override
  public int clearAll() {
    return jdbc.sql("delete from autra_banking_pix_subscription").update();
  }
}
