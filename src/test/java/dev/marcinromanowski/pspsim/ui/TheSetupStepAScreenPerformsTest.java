package dev.marcinromanowski.pspsim.ui;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.RecordedActions;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.SetupStepRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class TheSetupStepAScreenPerformsTest {

  private static final String THE_BANKING_SCREEN = "/ui/x/autra/pix-banking";

  private static final AccountSetup AFTER = new AccountSetup("merchant-1", "Done.", List.of());

  private final RecordedActions recorded = new RecordedActions();

  private final RedirectAttributesModelMap attributes = new RedirectAttributesModelMap();

  private static Map<String, String> theFormAsPosted() {
    LinkedHashMap<String, String> posted = new LinkedHashMap<>();
    posted.put("provider", "autra");
    posted.put("testRunId", "a-run");
    posted.put("accountId", "merchant-1");
    posted.put("step", "pix-webhook");
    posted.put("returnTo", THE_BANKING_SCREEN);
    posted.put("field.url", "https://merchant.example/pix");
    posted.put("field.eventTypes", "*");
    return posted;
  }

  @Test
  void a_step_the_provider_performed_is_announced_on_the_screen_the_form_came_from() {
    ProviderModuleDouble autra =
        new ProviderModuleDouble("autra").performingSteps(new SetupStepOutcome.Performed(AFTER));

    String where =
        theScreenOf(autra)
            .performed(
                "autra",
                "a-run",
                "merchant-1",
                "pix-webhook",
                THE_BANKING_SCREEN,
                theFormAsPosted(),
                attributes);

    assertThat(where).isEqualTo("redirect:" + THE_BANKING_SCREEN);
    LinkedHashMap<String, String> fields = new LinkedHashMap<>();
    fields.put("url", "https://merchant.example/pix");
    fields.put("eventTypes", "*");
    assertThat(autra.theStepsItWasAskedToPerform())
        .containsExactly(
            new SetupStepRequest(
                TestRunId.of("a-run"), "merchant-1", "pix-webhook", fields, ObjectOrigin.UI));
    assertThat(attributes.getFlashAttributes())
        .isEqualTo(
            Map.of(
                Done.ATTRIBUTE,
                "The provider performed setup step pix-webhook for account merchant-1."));
    assertThat(attributes).isEqualTo(Map.of("provider", "autra", "testRunId", "a-run"));
    AuditRecord row = recorded.written().getFirst();
    assertThat(recorded.written()).hasSize(1);
    assertThat(row.path()).isEqualTo("/ui/accounts/setup");
    assertThat(row.httpStatus()).isEqualTo(302);
    assertThat(row.origin()).isEqualTo(ObjectOrigin.UI);
  }

  @Test
  void a_step_the_provider_refused_is_drawn_on_that_screen_in_its_words_with_what_was_typed() {
    ProviderModuleDouble autra =
        new ProviderModuleDouble("autra")
            .performingSteps(new SetupStepOutcome.RefusedByTheProvider("no secret is active"));

    String where =
        theScreenOf(autra)
            .performed(
                "autra",
                "a-run",
                "merchant-1",
                "pix-webhook",
                THE_BANKING_SCREEN,
                theFormAsPosted(),
                attributes);

    assertThat(where).isEqualTo("redirect:" + THE_BANKING_SCREEN);
    assertThat(Map.<String, Object>copyOf(attributes.getFlashAttributes()))
        .containsEntry(TheScreenAFormIsAnsweredOn.THE_REFUSAL, "no secret is active")
        .containsEntry(
            WhatWasTyped.ATTRIBUTE,
            new WhatWasTyped(
                Map.of("url", "https://merchant.example/pix", "eventTypes", "*"),
                "pix-webhook",
                "merchant-1",
                null,
                null,
                null))
        .hasSize(2);
    assertThat(recorded.written())
        .singleElement()
        .satisfies(row -> assertThat(row.httpStatus()).isEqualTo(422));
  }

  @Test
  void a_request_no_row_can_carry_is_refused_on_that_screen_before_the_provider_is_asked() {
    ProviderModuleDouble autra =
        new ProviderModuleDouble("autra").performingSteps(new SetupStepOutcome.Performed(AFTER));

    String where =
        theScreenOf(autra)
            .performed("autra", "a-run", " ", "pix-key", THE_BANKING_SCREEN, Map.of(), attributes);

    assertThat(where).isEqualTo("redirect:" + THE_BANKING_SCREEN);
    assertThat(autra.theStepsItWasAskedToPerform()).isEmpty();
    assertThat(Map.<String, Object>copyOf(attributes.getFlashAttributes()))
        .containsEntry(
            TheScreenAFormIsAnsweredOn.THE_REFUSAL,
            "name the account the step is performed for: a one-time setup belongs to one account"
                + " this test run configures, and this request names none");
    assertThat(recorded.written())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.httpStatus()).isEqualTo(400);
              assertThat(row.path()).isEqualTo("/ui/accounts/setup");
              assertThat(row.origin()).isEqualTo(ObjectOrigin.UI);
              assertThat(row.testRunId()).isEqualTo(TestRunId.of("a-run"));
            });
  }

  @Test
  void a_form_naming_an_unknown_provider_is_sent_back_with_the_refusal_and_nothing_recorded() {
    ProviderModuleDouble autra =
        new ProviderModuleDouble("autra").performingSteps(new SetupStepOutcome.Performed(AFTER));

    String where =
        theScreenOf(autra)
            .performed("nobody", "a-run", "merchant-1", "pix-key", null, Map.of(), attributes);

    assertThat(where).isEqualTo("redirect:/ui/dashboard");
    assertThat(attributes.getFlashAttributes())
        .isEqualTo(
            Map.of(
                TheScreenAFormIsAnsweredOn.THE_REFUSAL,
                "unknown provider; this simulator knows [autra]"));
    assertThat(autra.theStepsItWasAskedToPerform()).isEmpty();
    assertThat(recorded.written()).isEmpty();
  }

  private TheSetupStepAScreenPerforms theScreenOf(ProviderModuleDouble autra) {
    ProviderRegistry providers = new ProviderRegistry(List.of(autra));
    return new TheSetupStepAScreenPerforms(
        providers,
        recorded.asTrail(),
        new TheScreenAFormIsAnsweredOn(
            new TheRail(
                new ContributedScreens(
                    List.of(
                        new ContributedScreen(
                            "autra",
                            "pix-banking",
                            "Pix",
                            RailGroup.DAILY_WORK,
                            16,
                            "Pix Banking"))),
                providers)),
        "the-default-run");
  }
}
