package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

record PixReversalQuery(
    String accountUuid,
    @Nullable PixReversalStatus status,
    @Nullable PixReversalReason reason,
    @Nullable Instant from,
    @Nullable Instant to) {

  static PixReversalQuery parsed(AutraApiCall call) {
    String account =
        call.queryParameter("accountUuid")
            .orElseThrow(() -> new BankingInputRejected("BAD_REQUEST", "accountUuid is required."));
    return new PixReversalQuery(
        account,
        filter(call, "status", PixReversalStatus::named),
        filter(call, "reason", PixReversalReason::named),
        filter(call, "from", PixReversalQuery::instant),
        filter(call, "to", PixReversalQuery::instant));
  }

  private static <T> @Nullable T filter(
      AutraApiCall call, String name, Function<String, Optional<T>> read) {
    if (!call.namesTheQueryParameter(name)) {
      return null;
    }
    return call.queryParameter(name)
        .flatMap(read)
        .orElseThrow(
            () -> new BankingInputRejected("BAD_REQUEST", "The " + name + " filter is invalid."));
  }

  private static Optional<Instant> instant(String value) {
    try {
      return Optional.of(OffsetDateTime.parse(value).toInstant());
    } catch (DateTimeParseException notADateTime) {
      return Optional.empty();
    }
  }

  boolean admits(PixReversal reversal, Instant now) {
    PixReversalStatus wanted = status;
    PixReversalReason named = reason;
    Instant earliest = from;
    Instant latest = to;
    return (wanted == null || reversal.statusAt(now) == wanted)
        && (named == null || reversal.reason() == named)
        && (earliest == null || !reversal.createdAt().isBefore(earliest))
        && (latest == null || reversal.createdAt().isBefore(latest));
  }
}
