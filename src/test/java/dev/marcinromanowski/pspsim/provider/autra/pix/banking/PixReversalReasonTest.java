package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PixReversalReasonTest {
  private static final Instant PAID = Instant.parse("2026-12-04T10:00:00.123456Z");

  @ParameterizedTest
  @CsvSource({
    "REFUND,MD06,90,REFUND_WINDOW_EXPIRED",
    "MED_OPERATIONAL,BE08,80,MED_WINDOW_EXPIRED",
    "MED_FRAUD,FR01,80,MED_WINDOW_EXPIRED"
  })
  void a_windowed_reason_closes_when_now_reaches_paid_at_plus_its_days(
      String name, String dock, long days, ReversalRefusal refusal) {
    PixReversalReason reason = PixReversalReason.named(name).orElseThrow();
    Instant end = PAID.plus(Duration.ofDays(days));
    assertThat(reason.dockReasonCode()).isEqualTo(dock);
    assertThat(reason.refusalAt(PAID, PAID)).isEmpty();
    assertThat(reason.refusalAt(PAID, end.minusNanos(1000))).isEmpty();
    assertThat(reason.refusalAt(PAID, end)).contains(refusal);
    assertThat(reason.refusalAt(PAID, end.plusSeconds(1))).contains(refusal);
  }

  @Test
  void withdraw_error_has_no_window_and_its_own_dock_code() {
    assertThat(PixReversalReason.WITHDRAW_ERROR.dockReasonCode()).isEqualTo("SL02");
    assertThat(PixReversalReason.WITHDRAW_ERROR.refusalAt(PAID, PAID.plus(Duration.ofDays(9999))))
        .isEmpty();
  }

  @Test
  void only_the_published_names_are_reasons_and_statuses() {
    assertThat(PixReversalReason.named("refund")).isEmpty();
    assertThat(PixReversalReason.named("OTHER")).isEmpty();
    assertThat(PixReversalStatus.named("COMPLETED")).contains(PixReversalStatus.COMPLETED);
    assertThat(PixReversalStatus.named("completed")).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "SENDING,PROCESSING,true",
    "ACCEPTED,PROCESSING,true",
    "COMPLETED,SUCCEEDED,true",
    "FAILED,FAILED,false",
    "REJECTED,FAILED,false"
  })
  void a_status_maps_to_the_kernel_and_says_whether_it_holds_the_original(
      PixReversalStatus status, NormalizedStatus normalized, boolean holds) {
    assertThat(status.normalized()).isEqualTo(normalized);
    assertThat(status.holdsTheOriginal()).isEqualTo(holds);
  }

  @ParameterizedTest
  @CsvSource({
    "ORIGINAL_REQUIRED,400",
    "ORIGINAL_NOT_FOUND,404",
    "REFUND_WINDOW_EXPIRED,409",
    "MED_WINDOW_EXPIRED,409",
    "INVALID_AMOUNT,400",
    "INSUFFICIENT_BALANCE,409"
  })
  void a_refusal_answers_its_http_status_with_a_message_and_a_subject(
      ReversalRefusal refusal, int status) {
    assertThat(refusal.status()).isEqualTo(status);
    assertThat(refusal.message()).isNotBlank().endsWith(".");
    assertThat(refusal.subject()).isNotBlank().endsWith(".");
  }
}
