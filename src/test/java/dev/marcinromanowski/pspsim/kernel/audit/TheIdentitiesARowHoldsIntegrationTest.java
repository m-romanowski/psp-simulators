package dev.marcinromanowski.pspsim.kernel.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunResolutionRule;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

class TheIdentitiesARowHoldsIntegrationTest extends PostgresBackedTest {

  private static final ProviderId PROVIDER = ProviderId.of("grow");

  private static final TestRunId RUN = TestRunId.of("the-widest-identities-a-row-holds");

  private static final Instant AT = Instant.parse("2026-12-07T12:00:00Z");

  private static final String EMOJI = Character.toString(0x1F600);

  private static final String STRING_DATA_RIGHT_TRUNCATION = "22001";

  private static final String WIDEST_ACCOUNT =
      EMOJI.repeat(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS);

  private static final String WIDEST_AUDIT_ID =
      EMOJI.repeat(AuditQuery.LONGEST_AUDIT_ID_A_ROW_HOLDS);

  @Autowired private AuditTrail trail;

  @Autowired private AuditReads reads;

  @Autowired private JdbcClient jdbc;

  @BeforeEach
  void aRunWhoseTrailHoldsNoRow() {
    trail.clear(PROVIDER, RUN);
  }

  @Test
  void the_account_column_is_exactly_as_wide_as_the_account_a_narrowing_admits() {
    assertThat(widthOf("account_id")).isEqualTo(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS);
  }

  @Test
  void the_audit_id_column_is_exactly_as_wide_as_the_audit_id_a_narrowing_admits() {
    assertThat(widthOf("audit_id")).isEqualTo(AuditQuery.LONGEST_AUDIT_ID_A_ROW_HOLDS);
  }

  @Test
  void the_widest_account_counted_in_code_points_is_stored_and_its_rows_are_the_narrowed_trail() {
    assertThat(WIDEST_ACCOUNT.length())
        .isGreaterThan(TheAccountARowNames.LONGEST_IDENTITY_A_ROW_HOLDS);
    trail.record(rowOf("aud_widest", WIDEST_ACCOUNT));
    trail.record(rowOf("aud_beside_the_widest", "merchant-1"));

    assertThat(auditIdsOf(null, WIDEST_ACCOUNT)).containsExactly("aud_widest");
  }

  @Test
  void an_account_one_code_point_wider_is_refused_by_the_column_as_by_the_narrowing() {
    String wider = WIDEST_ACCOUNT + EMOJI;

    assertRefusedAsTooWideForTheColumn(rowOf("aud_wider", wider));
    assertThatThrownBy(() -> auditIdsOf(null, wider))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "accountId must be at most 128 characters, which is the widest identity a row holds,"
                + " so a longer one names an account no row could carry");
  }

  @Test
  void the_widest_audit_id_counted_in_code_points_is_stored_and_narrows_the_trail_to_its_row() {
    assertThat(WIDEST_AUDIT_ID.length()).isGreaterThan(AuditQuery.LONGEST_AUDIT_ID_A_ROW_HOLDS);
    trail.record(rowOf(WIDEST_AUDIT_ID, "merchant-1"));
    trail.record(rowOf("aud_beside_the_widest", "merchant-1"));

    assertThat(auditIdsOf(WIDEST_AUDIT_ID, null)).containsExactly(WIDEST_AUDIT_ID);
  }

  @Test
  void an_audit_id_one_code_point_wider_is_refused_by_the_column_as_by_the_narrowing() {
    String wider = WIDEST_AUDIT_ID + EMOJI;

    assertRefusedAsTooWideForTheColumn(rowOf(wider, "merchant-1"));
    assertThatThrownBy(() -> auditIdsOf(wider, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "auditId must be at most 64 characters, which is the widest audit id a row holds, so a"
                + " longer one names an exchange no row could carry");
  }

  private void assertRefusedAsTooWideForTheColumn(AuditRecord row) {
    assertThatThrownBy(() -> trail.record(row))
        .isInstanceOf(DataIntegrityViolationException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class,
            refused -> assertThat(refused.getSQLState()).isEqualTo(STRING_DATA_RIGHT_TRUNCATION));
  }

  private @Nullable Integer widthOf(String column) {
    return jdbc.sql(
            "select character_maximum_length from information_schema.columns"
                + " where table_schema = current_schema()"
                + " and table_name = 'simulator_audit_record' and column_name = ?")
        .param(column)
        .query(Integer.class)
        .single();
  }

  private List<String> auditIdsOf(@Nullable String auditId, @Nullable String accountId) {
    AuditPage page =
        reads.pageOf(
            PROVIDER,
            new AuditQuery(
                RUN,
                auditId,
                accountId,
                null,
                null,
                null,
                null,
                List.of(),
                null,
                null,
                null,
                null,
                AuditQuery.DEFAULT_LIMIT));
    assertThat(page).isInstanceOf(AuditPage.Listed.class);
    return ((AuditPage.Listed) page).records().stream().map(AuditRecord::auditId).toList();
  }

  private static AuditRecord rowOf(String auditId, String accountId) {
    return new AuditRecord(
        auditId,
        RUN,
        TestRunResolutionRule.ACCOUNT_CREDENTIALS,
        PROVIDER,
        accountId,
        ObjectOrigin.PROVIDER_API,
        AuditDirection.OUTBOUND_RESPONSE,
        ProviderOutcome.SUCCESS,
        "POST",
        "/api/light",
        200,
        null,
        null,
        null,
        1,
        AT,
        Map.of(),
        Map.of(),
        null);
  }
}
