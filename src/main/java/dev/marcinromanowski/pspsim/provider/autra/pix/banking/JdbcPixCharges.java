package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

final class JdbcPixCharges implements PixCharges {
  private static final String WITH_RECEIPT =
      "select c.*, r.end_to_end, r.paid_at, r.event_id, r.tenant_id, r.payer, r.receipt_origin from autra_banking_pix_charge c left join autra_banking_pix_receipt r using (test_run_id, control_id) ";
  private final JdbcClient jdbc;

  JdbcPixCharges(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<PixCharge> underKey(TestRunId run, String owner, String account, String txId) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and banking_account_uuid = ? and tx_id = ?")
        .params(run.value(), owner, account, txId)
        .query(JdbcPixCharges::charge)
        .optional();
  }

  @Override
  public Optional<PixCharge> byVendorId(TestRunId run, String owner, String account, String id) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and banking_account_uuid = ? and (id = ? or tx_id = ?)")
        .params(run.value(), owner, account, id, id)
        .query(JdbcPixCharges::charge)
        .optional();
  }

  @Override
  public Optional<PixCharge> at(TestRunId run, PixChargeAddress address) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and banking_account_uuid = ? and id = ?")
        .params(run.value(), address.owner(), address.account(), address.id())
        .query(JdbcPixCharges::charge)
        .optional();
  }

  @Override
  public boolean insert(PixCharge charge) {
    return jdbc.sql(
                """
        insert into autra_banking_pix_charge
          (test_run_id, account_id, banking_account_uuid, id, control_id, tx_id, pix_key,
           amount, expiration_seconds, created_at, expires_at, qr_code, fingerprint, original_response, origin)
        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        on conflict (test_run_id, account_id, banking_account_uuid, id) do nothing
        """)
            .params(
                charge.run().value(),
                charge.address().owner(),
                charge.address().account(),
                charge.address().id(),
                charge.address().encoded(),
                charge.txId(),
                charge.pixKey(),
                charge.amount().toString(),
                charge.expirationSeconds(),
                charge.createdAt().atOffset(ZoneOffset.UTC),
                charge.expiresAt().atOffset(ZoneOffset.UTC),
                charge.qrCode(),
                charge.fingerprint(),
                charge.originalResponse(),
                charge.origin().name())
            .update()
        == 1;
  }

  @Override
  public List<ArrivalOf<PixCharge>> newestFirst(
      TestRunId run, @Nullable ProviderObjectCursor after, int limit) {
    return jdbc.sql(
            WITH_RECEIPT + "where c.test_run_id = ? and arrival < ? order by arrival desc limit ?")
        .params(run.value(), ProviderObjectCursor.walkingBackFrom(after), limit)
        .query((rs, row) -> new ArrivalOf<>(rs.getLong("arrival"), charge(rs, row)))
        .list();
  }

  @Override
  public List<PixCharge> atAll(TestRunId run, List<PixChargeAddress> addresses) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and c.control_id = any(?) order by arrival desc")
        .params(
            run.value(), addresses.stream().map(PixChargeAddress::encoded).toArray(String[]::new))
        .query(JdbcPixCharges::charge)
        .list();
  }

  @Override
  public Optional<Long> arrival(TestRunId run, PixChargeAddress address) {
    return jdbc.sql(
            "select arrival from autra_banking_pix_charge where test_run_id = ? and account_id = ? and banking_account_uuid = ? and id = ?")
        .params(run.value(), address.owner(), address.account(), address.id())
        .query(Long.class)
        .optional();
  }

  @Override
  public boolean hasCharges(TestRunId run, String owner) {
    return jdbc.sql(
            "select exists(select 1 from autra_banking_pix_charge where test_run_id = ? and account_id = ?)")
        .params(run.value(), owner)
        .query(Boolean.class)
        .single();
  }

  @Override
  public int clear(TestRunId run) {
    return jdbc.sql("delete from autra_banking_pix_charge where test_run_id = ?")
        .param(run.value())
        .update();
  }

  @Override
  public int clearAll() {
    return jdbc.sql("delete from autra_banking_pix_charge").update();
  }

  private static PixCharge charge(ResultSet rs, int row) throws SQLException {
    return new PixCharge(
        TestRunId.of(rs.getString("test_run_id")),
        new PixChargeAddress(
            rs.getString("account_id"), rs.getString("banking_account_uuid"), rs.getString("id")),
        rs.getString("tx_id"),
        rs.getString("pix_key"),
        new BigDecimal(rs.getString("amount")),
        rs.getLong("expiration_seconds"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
        rs.getString("qr_code"),
        rs.getString("fingerprint"),
        rs.getString("original_response"),
        ObjectOrigin.valueOf(rs.getString("origin")),
        JdbcPixReceipts.receipt(rs));
  }
}
