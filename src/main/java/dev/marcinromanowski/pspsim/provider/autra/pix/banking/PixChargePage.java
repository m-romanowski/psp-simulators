package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.spi.WhatAPayerPageMayLoad;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

final class PixChargePage {
  static final Map<String, String> HEADERS =
      WhatAPayerPageMayLoad.onADocumentDeclaring(
          WhatAPayerPageMayLoad.NOTHING_BUT_THE_PAGES_OWN_STYLE);

  private final SpringTemplateEngine templates;

  PixChargePage(SpringTemplateEngine templates) {
    this.templates = templates;
  }

  String missing() {
    return templates.process(
        "payer/autra/pix-banking-charge-missing.html", new Context(Locale.ROOT));
  }

  String rendered(PixCharge charge, Instant now) {
    return templates.process(
        "payer/autra/pix-banking-charge.html",
        new Context(
            Locale.ROOT,
            Map.of(
                "amount", charge.amount().toString(),
                "status", charge.statusAt(now),
                "reference", charge.txId(),
                "expiresAt", charge.expiresAt().toString())));
  }
}
