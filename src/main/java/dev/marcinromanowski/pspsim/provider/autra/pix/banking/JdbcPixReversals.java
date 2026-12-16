package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcPixReversals implements PixReversals {
  static final String WITH_ORIGINAL =
      "select v.*, v.released_at is not null as released, c.tx_id as original_tx_id, r.end_to_end as original_end_to_end from autra_banking_pix_reversal v join autra_banking_pix_charge c on c.test_run_id = v.test_run_id and c.control_id = v.original_control_id join autra_banking_pix_receipt r on r.test_run_id = v.test_run_id and r.control_id = v.original_control_id ";
  private static final String ORDERED = " order by v.created_at, v.id";
  private final JdbcClient jdbc;

  JdbcPixReversals(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<PixReversal> underKey(
      TestRunId run, String owner, String account, String businessKey) {
    return jdbc.sql(
            WITH_ORIGINAL
                + "where v.test_run_id = ? and v.account_id = ? and v.banking_account_uuid = ? and v.business_key = ?")
        .params(run.value(), owner, account, businessKey)
        .query(JdbcPixReversals::reversal)
        .optional();
  }

  @Override
  public Optional<PixReversal> byId(TestRunId run, String owner, String account, String id) {
    return jdbc.sql(
            WITH_ORIGINAL
                + "where v.test_run_id = ? and v.account_id = ? and v.banking_account_uuid = ? and v.id = ?")
        .params(run.value(), owner, account, id)
        .query(JdbcPixReversals::reversal)
        .optional();
  }

  @Override
  public Optional<PixReversal> at(TestRunId run, PixReversalAddress address) {
    return byId(run, address.owner(), address.account(), address.id());
  }

  @Override
  public List<PixReversal> atAll(TestRunId run, List<PixReversalAddress> addresses) {
    return jdbc.sql(
            WITH_ORIGINAL
                + "where v.test_run_id = ? and v.control_id = any(?) order by v.arrival desc")
        .params(
            run.value(), addresses.stream().map(PixReversalAddress::encoded).toArray(String[]::new))
        .query(JdbcPixReversals::reversal)
        .list();
  }

  @Override
  public List<PixReversal> ofAccount(TestRunId run, String owner, String account) {
    return jdbc.sql(
            WITH_ORIGINAL
                + "where v.test_run_id = ? and v.account_id = ? and v.banking_account_uuid = ?"
                + ORDERED)
        .params(run.value(), owner, account)
        .query(JdbcPixReversals::reversal)
        .list();
  }

  @Override
  public boolean insert(PixReversal reversal) {
    return jdbc.sql(
                """
        insert into autra_banking_pix_reversal
          (test_run_id, account_id, banking_account_uuid, id, control_id, original_control_id,
           business_key, end_to_end, amount, reason, description, created_at, lands_at, lands_as,
           reads_before_landing, last_error, answered_completed, released_at, origin)
        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        on conflict do nothing
        """)
            .param(reversal.run().value())
            .param(reversal.address().owner())
            .param(reversal.address().account())
            .param(reversal.address().id())
            .param(reversal.address().encoded())
            .param(reversal.original().encoded())
            .param(reversal.businessKey())
            .param(reversal.endToEnd())
            .param(reversal.amount())
            .param(reversal.reason().name())
            .param(reversal.description())
            .param(reversal.createdAt().atOffset(ZoneOffset.UTC))
            .param(reversal.landsAt().atOffset(ZoneOffset.UTC))
            .param(reversal.landsAs().name())
            .param(reversal.readsBeforeLanding().name())
            .param(reversal.lastError())
            .param(reversal.answeredCompleted())
            .param(reversal.releasedAtCreation())
            .param(reversal.origin().name())
            .update()
        == 1;
  }

  @Override
  public int releaseLandedFailures(TestRunId run, String owner, String account, Instant now) {
    return jdbc.sql(
            """
        update autra_banking_pix_reversal set released_at = ?
        where test_run_id = ? and account_id = ? and banking_account_uuid = ?
          and lands_as <> 'COMPLETED' and released_at is null and lands_at <= ?
        """)
        .params(
            now.atOffset(ZoneOffset.UTC), run.value(), owner, account, now.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void record(TestRunId run, PixReversalAddress address, PixReversalCompletedEvent event) {
    jdbc.sql(
            """
        insert into autra_banking_pix_reversal_event (test_run_id, control_id, event_id, occurred_at, body)
        values (?, ?, ?, ?, ?)
        """)
        .params(
            run.value(),
            address.encoded(),
            event.eventId(),
            event.occurredAt().atOffset(ZoneOffset.UTC),
            event.body())
        .update();
  }

  @Override
  public Optional<PixReversalCompletedEvent> event(TestRunId run, PixReversalAddress address) {
    return jdbc.sql(
            "select event_id, occurred_at, body from autra_banking_pix_reversal_event where test_run_id = ? and control_id = ?")
        .params(run.value(), address.encoded())
        .query(
            (rs, row) ->
                new PixReversalCompletedEvent(
                    rs.getString("event_id"),
                    rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                    rs.getString("body")))
        .optional();
  }

  @Override
  public List<ArrivalOf<PixReversal>> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit) {
    return jdbc.sql(
            WITH_ORIGINAL
                + "where v.test_run_id = ? and v.arrival < ? order by v.arrival desc limit ?")
        .params(run.value(), ProviderObjectCursor.walkingBackFrom(after), limit)
        .query((rs, row) -> new ArrivalOf<>(rs.getLong("arrival"), reversal(rs, row)))
        .list();
  }

  @Override
  public Optional<Long> arrival(TestRunId run, PixReversalAddress address) {
    return jdbc.sql(
            "select arrival from autra_banking_pix_reversal where test_run_id = ? and control_id = ?")
        .params(run.value(), address.encoded())
        .query(Long.class)
        .optional();
  }

  @Override
  public int clear(TestRunId run) {
    return jdbc.sql("delete from autra_banking_pix_reversal where test_run_id = ?")
        .param(run.value())
        .update();
  }

  @Override
  public int clearAll() {
    return jdbc.sql("delete from autra_banking_pix_reversal").update();
  }

  static PixReversal reversal(ResultSet rs, int row) throws SQLException {
    return new PixReversal(
        TestRunId.of(rs.getString("test_run_id")),
        new PixReversalAddress(
            rs.getString("account_id"), rs.getString("banking_account_uuid"), rs.getString("id")),
        PixChargeAddress.decoded(rs.getString("original_control_id")).orElseThrow(),
        rs.getString("original_tx_id"),
        rs.getString("original_end_to_end"),
        rs.getString("business_key"),
        rs.getString("end_to_end"),
        rs.getBigDecimal("amount"),
        PixReversalReason.valueOf(rs.getString("reason")),
        rs.getString("description"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getObject("lands_at", OffsetDateTime.class).toInstant(),
        PixReversalStatus.valueOf(rs.getString("lands_as")),
        PixReversalStatus.valueOf(rs.getString("reads_before_landing")),
        rs.getString("last_error"),
        rs.getBoolean("answered_completed"),
        rs.getBoolean("released"),
        ObjectOrigin.valueOf(rs.getString("origin")));
  }
}
