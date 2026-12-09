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
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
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
        .optional()
        .map(this::withReversals);
  }

  @Override
  public Optional<PixCharge> byVendorId(TestRunId run, String owner, String account, String id) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and banking_account_uuid = ? and (id = ? or tx_id = ?)")
        .params(run.value(), owner, account, id, id)
        .query(JdbcPixCharges::charge)
        .optional()
        .map(this::withReversals);
  }

  @Override
  public Optional<PixCharge> at(TestRunId run, PixChargeAddress address) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and banking_account_uuid = ? and id = ?")
        .params(run.value(), address.owner(), address.account(), address.id())
        .query(JdbcPixCharges::charge)
        .optional()
        .map(this::withReversals);
  }

  @Override
  public Optional<PixCharge> paidWith(
      TestRunId run, String owner, String account, String endToEnd) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and banking_account_uuid = ? and r.end_to_end = ?")
        .params(run.value(), owner, account, endToEnd)
        .query(JdbcPixCharges::charge)
        .optional()
        .map(this::withReversals);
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
    List<ArrivalOf<PixCharge>> arrived =
        jdbc.sql(
                WITH_RECEIPT
                    + "where c.test_run_id = ? and arrival < ? order by arrival desc limit ?")
            .params(run.value(), ProviderObjectCursor.walkingBackFrom(after), limit)
            .query((rs, row) -> new ArrivalOf<>(rs.getLong("arrival"), charge(rs, row)))
            .list();
    Map<String, List<PixReversal>> reversals =
        reversalsOf(run, arrived.stream().map(ArrivalOf::row).toList());
    return arrived.stream()
        .map(
            charge ->
                new ArrivalOf<>(
                    charge.arrival(),
                    charge
                        .row()
                        .withReversals(
                            reversals.getOrDefault(charge.row().address().encoded(), List.of()))))
        .toList();
  }

  @Override
  public List<PixCharge> atAll(TestRunId run, List<PixChargeAddress> addresses) {
    List<PixCharge> found =
        jdbc.sql(
                WITH_RECEIPT
                    + "where c.test_run_id = ? and c.control_id = any(?) order by arrival desc")
            .params(
                run.value(),
                addresses.stream().map(PixChargeAddress::encoded).toArray(String[]::new))
            .query(JdbcPixCharges::charge)
            .list();
    Map<String, List<PixReversal>> reversals = reversalsOf(run, found);
    return found.stream()
        .map(
            charge ->
                charge.withReversals(reversals.getOrDefault(charge.address().encoded(), List.of())))
        .toList();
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
  public List<PixCharge> paidTo(TestRunId run, String owner) {
    return jdbc.sql(
            WITH_RECEIPT
                + "where c.test_run_id = ? and account_id = ? and r.end_to_end is not null order by arrival desc")
        .params(run.value(), owner)
        .query(JdbcPixCharges::charge)
        .list();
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

  private PixCharge withReversals(PixCharge charge) {
    return charge.withReversals(
        reversalsOf(charge.run(), List.of(charge))
            .getOrDefault(charge.address().encoded(), List.of()));
  }

  private Map<String, List<PixReversal>> reversalsOf(TestRunId run, List<PixCharge> found) {
    List<String> addresses = found.stream().map(charge -> charge.address().encoded()).toList();
    return jdbc
        .sql(
            JdbcPixReversals.WITH_ORIGINAL
                + "where v.test_run_id = ? and v.original_control_id = any(?)")
        .params(run.value(), addresses.toArray(String[]::new))
        .query(JdbcPixReversals::reversal)
        .list()
        .stream()
        .collect(
            Collectors.groupingBy(reversal -> reversal.original().encoded(), Collectors.toList()));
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
        JdbcPixReceipts.receipt(rs),
        List.of());
  }
}
