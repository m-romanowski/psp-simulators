package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.NOW;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.RUN;
import static dev.marcinromanowski.pspsim.provider.autra.pix.banking.ReversalFixtures.reversal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PixReversalQueryTest {
  private static final PixReversal EARLY = reversal("a", "1", NOW);
  private static final PixReversal LATE =
      reversal(
          "b",
          "2",
          PixReversalReason.WITHDRAW_ERROR,
          null,
          NOW.plusSeconds(60),
          NOW.plusSeconds(120),
          PixReversalStatus.COMPLETED,
          null);

  @Test
  void a_query_without_filters_admits_every_reversal_of_its_account() {
    PixReversalQuery query = parse(Map.of("accountUuid", "bank"));
    assertThat(query.accountUuid()).isEqualTo("bank");
    assertThat(query.admits(EARLY, NOW)).isTrue();
    assertThat(query.admits(LATE, NOW)).isTrue();
  }

  @Test
  void status_is_read_at_the_given_moment() {
    PixReversalQuery accepted = parse(Map.of("accountUuid", "bank", "status", "ACCEPTED"));
    assertThat(accepted.admits(LATE, NOW.plusSeconds(119))).isTrue();
    assertThat(accepted.admits(LATE, NOW.plusSeconds(120))).isFalse();
    assertThat(accepted.admits(EARLY, NOW)).isFalse();
  }

  @Test
  void reason_matches_exactly() {
    PixReversalQuery query = parse(Map.of("accountUuid", "bank", "reason", "WITHDRAW_ERROR"));
    assertThat(query.admits(LATE, NOW)).isTrue();
    assertThat(query.admits(EARLY, NOW)).isFalse();
  }

  @Test
  void from_is_inclusive_and_to_is_exclusive_on_creation_time() {
    PixReversalQuery from = parse(Map.of("accountUuid", "bank", "from", "2026-12-04T10:01:00Z"));
    assertThat(from.admits(LATE, NOW)).isTrue();
    assertThat(from.admits(EARLY, NOW)).isFalse();
    PixReversalQuery to = parse(Map.of("accountUuid", "bank", "to", "2026-12-04T13:01:00+03:00"));
    assertThat(to.admits(LATE, NOW)).isFalse();
    assertThat(to.admits(EARLY, NOW)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "accountUuid=",
        "accountUuid=bank&status=DONE",
        "accountUuid=bank&status=",
        "accountUuid=bank&reason=refund",
        "accountUuid=bank&from=2026-12-04",
        "accountUuid=bank&to=yesterday"
      })
  void a_missing_account_or_an_invalid_filter_is_a_bad_request(String query) {
    Map<String, List<String>> parameters = new LinkedHashMap<>();
    for (String pair : query.split("&", -1)) {
      if (!pair.isEmpty()) {
        String[] parts = pair.split("=", -1);
        parameters.put(parts[0], List.of(parts[1]));
      }
    }
    assertThatThrownBy(
            () ->
                PixReversalQuery.parsed(
                    AutraApiCall.of(
                        "GET", AutraPixBanking.REVERSALS_PATH, Map.of(), parameters, "")))
        .isInstanceOfSatisfying(
            BankingInputRejected.class, error -> assertThat(error.code()).isEqualTo("BAD_REQUEST"));
  }

  @Test
  void the_listing_answers_admitted_reversals_in_the_repository_order() {
    PixReversals reversals = mock(PixReversals.class);
    when(reversals.ofAccount(RUN, "owner", "bank")).thenReturn(List.of(EARLY, LATE));
    var context = new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.PROVIDER_API);
    var account =
        new PixBankingAccounts.Account("bank", "tenant", "12345678000190", "owner-0001", Set.of());
    var all =
        ReadPixReversals.listed(call(Map.of("accountUuid", "bank")), account, reversals, context);
    assertThat(all.body().httpStatus()).isEqualTo(200);
    assertThat(all.providerObjectId()).isNull();
    assertThat(all.body().text())
        .isEqualTo(
            "{\"items\":["
                + AutraJsonWriter.toText(EARLY.jsonAt(NOW))
                + ","
                + AutraJsonWriter.toText(LATE.jsonAt(NOW))
                + "]}");
    var filtered =
        ReadPixReversals.listed(
            call(Map.of("accountUuid", "bank", "status", "COMPLETED")),
            account,
            reversals,
            context);
    assertThat(filtered.body().text()).contains("\"id\":\"a\"").doesNotContain("\"id\":\"b\"");
    var foreign =
        ReadPixReversals.listed(call(Map.of("accountUuid", "other")), account, reversals, context);
    assertThat(foreign.body().httpStatus()).isEqualTo(404);
    assertThat(foreign.body().text()).contains("ACCOUNT_NOT_FOUND");
    var invalid = ReadPixReversals.listed(call(Map.of()), account, reversals, context);
    assertThat(invalid.body().httpStatus()).isEqualTo(400);
    assertThat(invalid.body().text())
        .isEqualTo(
            "{\"errors\":[{\"code\":\"BAD_REQUEST\",\"msg\":\"accountUuid is required.\"}]}");
  }

  private static PixReversalQuery parse(Map<String, String> parameters) {
    return PixReversalQuery.parsed(call(parameters));
  }

  private static AutraApiCall call(Map<String, String> parameters) {
    Map<String, List<String>> query = new LinkedHashMap<>();
    parameters.forEach((name, value) -> query.put(name, List.of(value)));
    return AutraApiCall.of("GET", AutraPixBanking.REVERSALS_PATH, Map.of(), query, "");
  }
}
