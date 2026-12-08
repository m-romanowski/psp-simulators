package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.audit.TheAccountARowNames;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;

public record SetupStepRequest(
    TestRunId testRunId,
    String accountId,
    String step,
    SequencedMap<String, String> fields,
    ObjectOrigin askedBy) {

  public static final String ACCOUNT_ID = "accountId";

  public static final String STEP = "step";

  public static final String A_FIELD_KEY = "the key of a field";

  public SetupStepRequest {
    if (accountId.isBlank()) {
      throw new IllegalArgumentException(
          "name the account the step is performed for: a one-time setup belongs to one account"
              + " this test run configures, and this request names none");
    }
    TheAccountARowNames.refuseAnIdentityNoRowCouldCarry(ACCOUNT_ID, accountId);
    if (step.isBlank()) {
      throw new IllegalArgumentException(
          "name the step to perform by the key the setup read gives it, and this request names"
              + " none");
    }
    ANulCharacter.refuseIn(STEP, step);
    for (String key : fields.keySet()) {
      ANulCharacter.refuseIn(A_FIELD_KEY, key);
    }
    if (askedBy == ObjectOrigin.PROVIDER_API) {
      throw new IllegalArgumentException(
          "a client's request reaches a setup step through the provider's own route, which checks"
              + " the credential that route publishes, so a request that arrived that way is never"
              + " performed through this port");
    }
    if (askedBy == ObjectOrigin.SCHEDULED_JOB) {
      throw new IllegalArgumentException(
          "the delivery queue moves the callbacks a payment has already caused and sets nothing"
              + " up, so no scheduled job performs a setup step through this port");
    }
    fields = Collections.unmodifiableSequencedMap(new LinkedHashMap<>(fields));
  }

  public static SetupStepRequest of(
      TestRunId testRunId,
      @Nullable String accountId,
      @Nullable String step,
      @Nullable Map<String, String> fields,
      ObjectOrigin askedBy) {
    SequencedMap<String, String> supplied = new LinkedHashMap<>();
    if (fields != null) {
      for (Map.Entry<String, String> field : fields.entrySet()) {
        if (field.getValue() == null) {
          throw new IllegalArgumentException(
              "field "
                  + field.getKey()
                  + " carries no value, and the fields of a setup step are a JSON object whose"
                  + " every value is a string");
        }
        supplied.put(field.getKey(), field.getValue());
      }
    }
    return new SetupStepRequest(
        testRunId,
        accountId == null ? "" : accountId.strip(),
        step == null ? "" : step.strip(),
        supplied,
        askedBy);
  }
}
