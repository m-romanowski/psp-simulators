package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcPixKeys implements PixKeys {
  private final JdbcClient jdbc;

  JdbcPixKeys(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<PixKey> of(TestRunId run, String accountId) {
    return jdbc.sql(
            """
            select value, banking_account_uuid, created_at from autra_banking_pix_key
            where test_run_id = ? and account_id = ? order by created_at, value
            """)
        .params(run.value(), accountId)
        .query(
            (rs, row) ->
                new PixKey(
                    rs.getString("value"),
                    rs.getString("banking_account_uuid"),
                    rs.getTimestamp("created_at").toInstant()))
        .list();
  }

  @Override
  public boolean insertIfAbsent(TestRunId run, String accountId, PixKey key) {
    return jdbc.sql(
                """
            insert into autra_banking_pix_key
                (test_run_id, account_id, value, banking_account_uuid, created_at)
            values (?, ?, ?, ?, ?) on conflict (test_run_id, value) do nothing
            """)
            .params(
                run.value(),
                accountId,
                key.value(),
                key.accountUuid(),
                key.createdAt().atOffset(ZoneOffset.UTC))
            .update()
        == 1;
  }

  @Override
  public boolean hasKeys(TestRunId run, String accountId) {
    return jdbc.sql(
            "select exists(select 1 from autra_banking_pix_key where test_run_id = ? and account_id = ?)")
        .params(run.value(), accountId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public int clear(TestRunId run) {
    return jdbc.sql("delete from autra_banking_pix_key where test_run_id = ?")
        .param(run.value())
        .update();
  }

  @Override
  public int clearAll() {
    return jdbc.sql("delete from autra_banking_pix_key").update();
  }
}
