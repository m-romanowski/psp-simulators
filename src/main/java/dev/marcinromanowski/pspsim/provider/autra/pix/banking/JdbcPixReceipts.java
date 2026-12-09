package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcPixReceipts implements PixReceipts {
  private final JdbcClient jdbc;

  JdbcPixReceipts(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void record(PixCharge charge, PixReceipt receipt, PixReceivedEvent event) {
    jdbc.sql(
            """
        insert into autra_banking_pix_receipt
          (test_run_id, control_id, end_to_end, paid_at, event_id, tenant_id, payer, receipt_origin)
        values (?, ?, ?, ?, ?, ?, ?, ?)
        """)
        .params(
            charge.run().value(),
            charge.address().encoded(),
            receipt.endToEnd(),
            receipt.paidAt().atOffset(ZoneOffset.UTC),
            receipt.eventId(),
            receipt.tenantId(),
            AutraJsonWriter.toText(receipt.payer()),
            receipt.origin().name())
        .update();
    jdbc.sql(
            """
        insert into autra_banking_pix_received_event (test_run_id, control_id, event_id, occurred_at, body)
        values (?, ?, ?, ?, ?)
        """)
        .params(
            charge.run().value(),
            charge.address().encoded(),
            event.eventId(),
            event.occurredAt().atOffset(ZoneOffset.UTC),
            event.body())
        .update();
    jdbc.sql(
            """
        insert into autra_banking_balance (test_run_id, account_id, banking_account_uuid, balance)
        values (?, ?, ?, ?)
        on conflict (test_run_id, account_id, banking_account_uuid)
        do update set balance = autra_banking_balance.balance + excluded.balance
        """)
        .params(
            charge.run().value(),
            charge.address().owner(),
            charge.address().account(),
            charge.amount())
        .update();
  }

  @Override
  public Optional<PixReceivedEvent> event(TestRunId run, PixChargeAddress address) {
    return jdbc.sql(
            "select event_id, occurred_at, body from autra_banking_pix_received_event where test_run_id = ? and control_id = ?")
        .params(run.value(), address.encoded())
        .query(
            (rs, row) ->
                new PixReceivedEvent(
                    rs.getString("event_id"),
                    rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                    rs.getString("body")))
        .optional();
  }

  @Override
  public BigDecimal balance(TestRunId run, String owner, String account) {
    return jdbc.sql(
            "select balance from autra_banking_balance where test_run_id = ? and account_id = ? and banking_account_uuid = ?")
        .params(run.value(), owner, account)
        .query(BigDecimal.class)
        .optional()
        .orElse(BigDecimal.ZERO);
  }

  @Override
  public int debit(TestRunId run, String owner, String account, BigDecimal amount) {
    return jdbc.sql(
            "update autra_banking_balance set balance = balance - ? where test_run_id = ? and account_id = ? and banking_account_uuid = ?")
        .params(amount, run.value(), owner, account)
        .update();
  }

  @Override
  public int clear(TestRunId run) {
    return jdbc.sql("delete from autra_banking_balance where test_run_id = ?")
        .param(run.value())
        .update();
  }

  @Override
  public int clearAll() {
    return jdbc.sql("delete from autra_banking_balance").update();
  }

  static @Nullable PixReceipt receipt(ResultSet rs) throws SQLException {
    String endToEnd = rs.getString("end_to_end");
    if (endToEnd == null) {
      return null;
    }
    return new PixReceipt(
        endToEnd,
        rs.getObject("paid_at", OffsetDateTime.class).toInstant(),
        rs.getString("event_id"),
        rs.getString("tenant_id"),
        AutraJsonReader.objectIn(rs.getString("payer")).orElseThrow(),
        ObjectOrigin.valueOf(rs.getString("receipt_origin")));
  }
}
