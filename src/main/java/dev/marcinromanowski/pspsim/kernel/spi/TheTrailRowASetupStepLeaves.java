package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.kernel.audit.ActionFacts;
import dev.marcinromanowski.pspsim.kernel.audit.ActionVerdict;
import dev.marcinromanowski.pspsim.kernel.audit.AuditedAction;
import dev.marcinromanowski.pspsim.kernel.audit.TheAccountARowNames;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class TheTrailRowASetupStepLeaves {

  public static final String THE_METHOD_A_STEP_IS_PERFORMED_WITH = "POST";

  public static final String THE_STEP_IT_ASKED_THIS_PROVIDER_TO_PERFORM =
      "the setup step it asked this provider to perform";

  public static final String ACCOUNT_ID = SetupStepRequest.ACCOUNT_ID;

  public static final String STEP = SetupStepRequest.STEP;

  public static final String FIELDS_SUPPLIED = "fieldsSupplied";

  public static final String REFUSED_BECAUSE = ActionFacts.REFUSED_BECAUSE;

  public static final String THIS_RUN_CONFIGURES_NO_SUCH_ACCOUNT =
      "this test run configures no account of this provider under that accountId, so there is no"
          + " one-time setup to perform a step of";

  public static final String THIS_PROVIDER_DECLARES_NO_SETUP =
      "this provider declares no one-time setup, so there is no step to perform";

  private TheTrailRowASetupStepLeaves() {}

  public static AuditedAction of(
      ProviderId provider,
      String path,
      SetupStepRequest request,
      SetupStepOutcome outcome,
      int theStatusAPerformedStepIsAnsweredWith) {
    return new AuditedAction(
        provider,
        request.testRunId(),
        request.askedBy(),
        THE_METHOD_A_STEP_IS_PERFORMED_WITH,
        path,
        theVerdictOf(outcome, theStatusAPerformedStepIsAnsweredWith),
        null,
        theFactsOf(request, outcome),
        null,
        request.accountId());
  }

  public static AuditedAction ofARequestTurnedAwayBeforeTheProviderWasReached(
      ProviderId provider,
      TestRunId testRunId,
      ObjectOrigin askedBy,
      String path,
      @Nullable String accountId,
      @Nullable String step,
      String inItsOwnWords) {
    String carried = TheAccountARowNames.theIdentityARowCanCarryOrNone(accountId);
    return AuditedAction.refusing(
            provider,
            testRunId,
            askedBy,
            THE_METHOD_A_STEP_IS_PERFORMED_WITH,
            path,
            ActionVerdict.rejected(theSubjectOfARefusal()),
            ActionFacts.none()
                .and(ACCOUNT_ID, carried)
                .and(STEP, step == null || !ANulCharacter.isAbsentFrom(step) ? null : step)
                .and(REFUSED_BECAUSE, inItsOwnWords)
                .asRecorded())
        .theAccountItActedFor(carried);
  }

  public static ActionVerdict theVerdictOf(
      SetupStepOutcome outcome, int theStatusAPerformedStepIsAnsweredWith) {
    return switch (outcome) {
      case SetupStepOutcome.Performed _ ->
          ActionVerdict.applied(theStatusAPerformedStepIsAnsweredWith);
      case SetupStepOutcome.RefusedByTheProvider _ -> ActionVerdict.refused(theSubjectOfARefusal());
      case SetupStepOutcome.NoSuchStep _ -> ActionVerdict.notFound(theSubjectOfARefusal());
      case SetupStepOutcome.NoSuchAccount _ -> ActionVerdict.notFound(theSubjectOfARefusal());
      case SetupStepOutcome.NoSetupDeclared _ -> ActionVerdict.notFound(theSubjectOfARefusal());
    };
  }

  public static @Nullable String theRefusalOf(SetupStepOutcome outcome) {
    return switch (outcome) {
      case SetupStepOutcome.Performed _ -> null;
      case SetupStepOutcome.RefusedByTheProvider refused -> refused.inItsOwnWords();
      case SetupStepOutcome.NoSuchStep noSuchStep -> noSuchStep.theStepsItHas();
      case SetupStepOutcome.NoSuchAccount _ -> THIS_RUN_CONFIGURES_NO_SUCH_ACCOUNT;
      case SetupStepOutcome.NoSetupDeclared _ -> THIS_PROVIDER_DECLARES_NO_SETUP;
    };
  }

  private static RefusalSubject theSubjectOfARefusal() {
    return RefusalSubject.noObjectWasNamed(THE_STEP_IT_ASKED_THIS_PROVIDER_TO_PERFORM);
  }

  private static Map<String, List<String>> theFactsOf(
      SetupStepRequest request, SetupStepOutcome outcome) {
    return ActionFacts.none()
        .and(ACCOUNT_ID, request.accountId())
        .and(STEP, request.step())
        .andEach(FIELDS_SUPPLIED, List.copyOf(request.fields().keySet()))
        .and(REFUSED_BECAUSE, theRefusalOf(outcome))
        .asRecorded();
  }
}
