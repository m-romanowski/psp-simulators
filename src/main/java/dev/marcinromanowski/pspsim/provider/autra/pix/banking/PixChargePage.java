package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.spi.WhatAPayerPageMayLoad;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.ApplicationContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;

final class PixChargePage {
  static final Map<String, String> HEADERS =
      WhatAPayerPageMayLoad.onADocumentDeclaring(
          WhatAPayerPageMayLoad.NOTHING_BUT_THE_PAGES_OWN_STYLE + "; form-action 'self'");

  private final SpringTemplateEngine templates;
  private final ApplicationContext application;

  PixChargePage(SpringTemplateEngine templates, ApplicationContext application) {
    this.templates = templates;
    this.application = application;
  }

  String missing() {
    return templates.process("payer/autra/pix-banking-charge-missing.html", context(Map.of()));
  }

  String rendered(PixCharge charge, Instant now) {
    return templates.process(
        "payer/autra/pix-banking-charge.html",
        context(
            Map.of(
                "amount",
                charge.amount().toString(),
                "status",
                charge.statusAt(now),
                "reference",
                charge.txId(),
                "expiresAt",
                charge.expiresAt().toString(),
                "payable",
                Boolean.toString(charge.payableAt(now)),
                "run",
                charge.run().value(),
                "charge",
                charge.address().encoded(),
                "action",
                AutraPixBanking.PAYER_PATH)));
  }

  private Context context(Map<String, Object> values) {
    Context context = new Context(Locale.ROOT, values);
    context.setVariable(
        ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
        new ThymeleafEvaluationContext(application, null));
    return context;
  }
}
