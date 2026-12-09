package dev.marcinromanowski.pspsim.ui;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.audit.ActionTrail;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepControl;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepRequest;
import dev.marcinromanowski.pspsim.kernel.spi.TheParameterATestersValueArrivesUnder;
import dev.marcinromanowski.pspsim.kernel.spi.TheTrailRowASetupStepLeaves;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Component
public final class TheSetupStepAScreenPerforms {

  public static final String PATH = "/ui/accounts/setup";

  public static final String WHEN_THE_FORM_NAMES_NO_SCREEN = "/ui/dashboard";

  public static final int THE_STATUS_THIS_SCREEN_ANSWERS_A_PERFORMED_STEP_WITH =
      HttpStatus.FOUND.value();

  private final ProviderRegistry providers;
  private final ActionTrail actions;
  private final TheScreenAFormIsAnsweredOn answers;
  private final TestRunId defaultTestRun;

  TheSetupStepAScreenPerforms(
      ProviderRegistry providers,
      ActionTrail actions,
      TheScreenAFormIsAnsweredOn answers,
      @Value("${simulator.default-test-run-id}") String defaultTestRunId) {
    this.providers = providers;
    this.actions = actions;
    this.answers = answers;
    this.defaultTestRun = TestRunId.of(defaultTestRunId);
  }

  public String performed(
      @Nullable String provider,
      @Nullable String testRunId,
      @Nullable String accountId,
      @Nullable String step,
      @Nullable String returnTo,
      Map<String, String> parameters,
      RedirectAttributes attributes) {
    Selection selection = Selection.of(provider, testRunId, providers, defaultTestRun);
    if (!(selection instanceof Selection.Chosen chosen)) {
      return answers.aSelectionThatChoseNothingIsCarriedTo(
          returnTo, WHEN_THE_FORM_NAMES_NO_SCREEN, selection, attributes);
    }
    Map<String, String> submitted =
        TheParameterATestersValueArrivesUnder.theValuesAFormPostedUnderIt(parameters);
    WhatWasTyped typed = WhatWasTyped.theFieldsTypedFor(accountId, step, submitted);
    SetupStepRequest request;
    try {
      request =
          SetupStepRequest.of(chosen.testRunId(), accountId, step, submitted, ObjectOrigin.UI);
    } catch (IllegalArgumentException unreadable) {
      String refusal = String.valueOf(unreadable.getMessage());
      actions.record(
          TheTrailRowASetupStepLeaves.ofARequestTurnedAwayBeforeTheProviderWasReached(
              chosen.module().id(),
              chosen.testRunId(),
              ObjectOrigin.UI,
              PATH,
              accountId,
              step,
              refusal));
      return answers.aRefusalIsCarriedTo(
          returnTo, WHEN_THE_FORM_NAMES_NO_SCREEN, refusal, chosen, typed, attributes);
    }
    SetupStepOutcome outcome =
        SetupStepControl.perform(
            chosen.module(),
            request,
            actions,
            PATH,
            THE_STATUS_THIS_SCREEN_ANSWERS_A_PERFORMED_STEP_WITH);
    String refusal = TheTrailRowASetupStepLeaves.theRefusalOf(outcome);
    if (refusal != null) {
      return answers.aRefusalIsCarriedTo(
          returnTo, WHEN_THE_FORM_NAMES_NO_SCREEN, refusal, chosen, typed, attributes);
    }
    return answers.aDoneStepIsAnnouncedOn(
        returnTo,
        WHEN_THE_FORM_NAMES_NO_SCREEN,
        Done.theSetupStepIsPerformed(request.step(), request.accountId()),
        chosen,
        attributes);
  }
}
