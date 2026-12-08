package dev.marcinromanowski.pspsim.ui;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class AccountSetupController {

  private final TheSetupStepAScreenPerforms steps;

  AccountSetupController(TheSetupStepAScreenPerforms steps) {
    this.steps = steps;
  }

  @PostMapping(TheSetupStepAScreenPerforms.PATH)
  String performASetupStep(
      @RequestParam(required = false) @Nullable String provider,
      @RequestParam(required = false) @Nullable String testRunId,
      @RequestParam(required = false) @Nullable String accountId,
      @RequestParam(required = false) @Nullable String step,
      @RequestParam(required = false) @Nullable String returnTo,
      @RequestParam Map<String, String> parameters,
      RedirectAttributes attributes) {
    return steps.performed(provider, testRunId, accountId, step, returnTo, parameters, attributes);
  }
}
