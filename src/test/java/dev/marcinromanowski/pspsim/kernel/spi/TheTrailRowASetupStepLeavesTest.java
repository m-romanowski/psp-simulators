package dev.marcinromanowski.pspsim.kernel.spi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ActionVerdict;
import dev.marcinromanowski.pspsim.kernel.audit.AuditedAction;
import dev.marcinromanowski.pspsim.kernel.audit.RefusedActionStatus;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TheTrailRowASetupStepLeavesTest {

  private static final ProviderId PROVIDER = ProviderId.of("aprovider");

  private static final TestRunId RUN = TestRunId.of("run-a");

  private static final String PATH = "/__simulator/aprovider/accounts/merchant-1/setup/pix-webhook";

  private static final AccountSetup AFTER = new AccountSetup("merchant-1", "One step.", List.of());

  private static final RefusalSubject THE_STEP =
      RefusalSubject.noObjectWasNamed("the setup step it asked this provider to perform");

  private static SetupStepRequest aRequest() {
    LinkedHashMap<String, String> fields = new LinkedHashMap<>();
    fields.put("url", "https://merchant.example/pix");
    fields.put("secret", "a-secret-a-tester-typed-0123456789");
    return new SetupStepRequest(RUN, "merchant-1", "pix-webhook", fields, ObjectOrigin.UI);
  }

  @Test
  void a_performed_step_is_recorded_with_its_account_its_step_and_the_names_of_its_fields_only() {
    AuditedAction row =
        TheTrailRowASetupStepLeaves.of(
            PROVIDER, PATH, aRequest(), new SetupStepOutcome.Performed(AFTER), 302);

    assertThat(row)
        .isEqualTo(
            new AuditedAction(
                PROVIDER,
                RUN,
                ObjectOrigin.UI,
                "POST",
                PATH,
                new ActionVerdict.Applied(302),
                null,
                Map.of(
                    "accountId", List.of("merchant-1"),
                    "step", List.of("pix-webhook"),
                    "fieldsSupplied", List.of("url", "secret")),
                null,
                "merchant-1"));
    assertThat(row.facts().keySet()).containsExactly("accountId", "step", "fieldsSupplied");
    assertThat(row.toString())
        .as("a field's value may be a credential a tester typed, so the trail names fields only")
        .doesNotContain("a-secret-a-tester-typed-0123456789")
        .doesNotContain("https://merchant.example/pix");
  }

  @Test
  void a_step_performed_with_no_field_records_no_field_names() {
    AuditedAction row =
        TheTrailRowASetupStepLeaves.of(
            PROVIDER,
            PATH,
            new SetupStepRequest(
                RUN, "merchant-1", "pix-key", new LinkedHashMap<>(), ObjectOrigin.CONTROL_API),
            new SetupStepOutcome.Performed(AFTER),
            200);

    assertThat(row.facts())
        .isEqualTo(Map.of("accountId", List.of("merchant-1"), "step", List.of("pix-key")));
    assertThat(row.httpStatus()).isEqualTo(200);
    assertThat(row.origin()).isEqualTo(ObjectOrigin.CONTROL_API);
  }

  @Test
  void a_refusal_by_the_provider_is_recorded_as_refused_in_the_providers_words() {
    AuditedAction row =
        TheTrailRowASetupStepLeaves.of(
            PROVIDER,
            PATH,
            aRequest(),
            new SetupStepOutcome.RefusedByTheProvider("the url is not one we deliver to"),
            302);

    assertThat(row.verdict())
        .isEqualTo(new ActionVerdict.Refused(RefusedActionStatus.REFUSED, THE_STEP));
    assertThat(row.httpStatus()).isEqualTo(422);
    assertThat(row.facts())
        .containsEntry("refusedBecause", List.of("the url is not one we deliver to"));
    assertThat(row.accountId()).isEqualTo("merchant-1");
  }

  @Test
  void a_step_account_or_setup_that_is_not_there_is_recorded_as_not_found() {
    Map<SetupStepOutcome, String> notThere =
        Map.of(
            new SetupStepOutcome.NoSuchStep("the setup has steps pix-key and pix-webhook"),
            "the setup has steps pix-key and pix-webhook",
            new SetupStepOutcome.NoSuchAccount(),
            "this test run configures no account of this provider under that accountId, so there"
                + " is no one-time setup to perform a step of",
            new SetupStepOutcome.NoSetupDeclared(),
            "this provider declares no one-time setup, so there is no step to perform");
    notThere.forEach(
        (outcome, words) -> {
          AuditedAction row =
              TheTrailRowASetupStepLeaves.of(PROVIDER, PATH, aRequest(), outcome, 200);
          assertThat(row.verdict())
              .isEqualTo(new ActionVerdict.Refused(RefusedActionStatus.NOT_FOUND, THE_STEP));
          assertThat(row.facts()).containsEntry("refusedBecause", List.of(words));
          assertThat(TheTrailRowASetupStepLeaves.theRefusalOf(outcome)).isEqualTo(words);
        });
  }

  @Test
  void a_performed_step_has_no_refusal_to_report() {
    assertThat(TheTrailRowASetupStepLeaves.theRefusalOf(new SetupStepOutcome.Performed(AFTER)))
        .isNull();
    assertThat(TheTrailRowASetupStepLeaves.theVerdictOf(new SetupStepOutcome.Performed(AFTER), 200))
        .isEqualTo(new ActionVerdict.Applied(200));
  }

  @Test
  void a_request_turned_away_before_the_provider_was_reached_is_rejected_with_the_reason() {
    AuditedAction row =
        TheTrailRowASetupStepLeaves.ofARequestTurnedAwayBeforeTheProviderWasReached(
            PROVIDER, RUN, ObjectOrigin.CONTROL_API, PATH, "merchant-1", "pix-key", "why not");

    assertThat(row)
        .isEqualTo(
            new AuditedAction(
                PROVIDER,
                RUN,
                ObjectOrigin.CONTROL_API,
                "POST",
                PATH,
                new ActionVerdict.Refused(RefusedActionStatus.REJECTED, THE_STEP),
                null,
                Map.of(
                    "accountId", List.of("merchant-1"),
                    "step", List.of("pix-key"),
                    "refusedBecause", List.of("why not")),
                null,
                "merchant-1"));
  }

  @Test
  void a_turned_away_request_leaves_out_an_account_or_step_no_row_can_carry() {
    AuditedAction row =
        TheTrailRowASetupStepLeaves.ofARequestTurnedAwayBeforeTheProviderWasReached(
            PROVIDER, RUN, ObjectOrigin.UI, PATH, "merchant\u00001", "pix\u0000key", "why not");

    assertThat(row.facts()).isEqualTo(Map.of("refusedBecause", List.of("why not")));
    assertThat(row.accountId()).isNull();

    AuditedAction unnamed =
        TheTrailRowASetupStepLeaves.ofARequestTurnedAwayBeforeTheProviderWasReached(
            PROVIDER, RUN, ObjectOrigin.UI, PATH, null, null, "why not");
    assertThat(unnamed.facts()).isEqualTo(Map.of("refusedBecause", List.of("why not")));
  }
}
