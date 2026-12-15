package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.idempotency.FingerprintedRequest;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedOutcome;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedScope;
import dev.marcinromanowski.pspsim.kernel.idempotency.RequestFingerprint;
import dev.marcinromanowski.pspsim.kernel.testrun.FingerprintKeys;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.ObjectMapper;

public final class KeyedExchangeLog {

  public static final String THE_BODY_IS = "application/json";

  private final ProviderKeyMechanisms mechanisms;
  private final FingerprintKeys keys;
  private final KeyedExchangeRows rows;
  private final SequencedRows sequenced;
  private final ObjectMapper json;

  public KeyedExchangeLog(
      ProviderKeyMechanisms mechanisms,
      FingerprintKeys keys,
      KeyedExchangeRows rows,
      SequencedRows sequenced,
      ObjectMapper json) {
    this.mechanisms = mechanisms;
    this.keys = keys;
    this.rows = rows;
    this.sequenced = sequenced;
    this.json = json;
  }

  public static void recordedThenCompleted(Runnable record, Runnable complete) {
    try {
      record.run();
    } catch (RuntimeException notRecorded) {
      try {
        complete.run();
      } catch (RuntimeException notCompleted) {
        notRecorded.addSuppressed(notCompleted);
      }
      throw notRecorded;
    }
    complete.run();
  }

  public String fingerprintOf(TestRunId testRunId, FingerprintedRequest request) {
    return RequestFingerprint.of(keys.of(testRunId), request);
  }

  public void record(KeyedObservation observed) {
    DeclaredKey declared = mechanisms.declarationOf(observed.keyName(), observed.operation());
    refuseAGroupTwoDeclarationsCouldShare(declared, observed);
    KeyRole role = declared.role();
    KeyedOutcome outcome = observed.outcome();
    KeyedAnswer answer = observed.answer();
    KeyedExchangeRow row =
        new KeyedExchangeRow(
            observed.testRunId(),
            observed.accountId(),
            observed.keyName(),
            observed.keyValue(),
            observed.scope(),
            observed.operation(),
            fingerprintOf(observed.testRunId(), observed.request()),
            outcome.recordedWhereNoRequestRanTheOperation(),
            outcome.recordedAfterTheRequestThatRanTheOperation(role),
            answer == null ? null : answer.httpStatus(),
            answer == null ? null : THE_BODY_IS,
            withheldBodyOf(answer),
            observed.providerObjectId(),
            observed.stateChanged(),
            observed.transportFault(),
            observed.at());
    sequenced.recorded(
        "provider "
            + mechanisms.provider().value()
            + " answered a request under key "
            + observed.keyName()
            + ", and that exchange",
        () -> rows.recordedAtTheNextFreeSequence(row));
  }

  private void refuseAGroupTwoDeclarationsCouldShare(
      DeclaredKey declared, KeyedObservation observed) {
    if (declared.operations().isEmpty()
        || observed.operation().equals(observed.scope().dimensions().get(KeyedScope.OPERATION))) {
      return;
    }
    throw new IllegalArgumentException(
        "provider "
            + mechanisms.provider().value()
            + " recorded a request under key "
            + observed.keyName()
            + " for "
            + observed.operation()
            + " in a scope whose "
            + KeyedScope.OPERATION
            + " is not that operation, and that key is declared per operation, so requests read"
            + " under two declarations could share one exchange");
  }

  private @Nullable String withheldBodyOf(@Nullable KeyedAnswer answer) {
    if (answer == null) {
      return null;
    }
    return json.writeValueAsString(mechanisms.withholding().withheld(answer.fields()));
  }
}
