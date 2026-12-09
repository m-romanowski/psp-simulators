package dev.marcinromanowski.pspsim.ui;

import java.util.Map;
import org.jspecify.annotations.Nullable;

public record WhatWasTyped(
    Map<String, String> fields,
    @Nullable String theWayTheFieldsWereTypedFor,
    @Nullable String theAccountTheFieldsWereTypedOn,
    @Nullable String theObjectAStepWasChosenFor,
    @Nullable String theStepThePayerTook,
    @Nullable String theCardThePayerNamed) {

  public static final String ATTRIBUTE = "typed";

  public WhatWasTyped {
    fields = Map.copyOf(fields);
  }

  public static WhatWasTyped nothing() {
    return new WhatWasTyped(Map.of(), null, null, null, null, null);
  }

  public static WhatWasTyped theFieldsTypedFor(
      @Nullable String accountId, @Nullable String startedAs, Map<String, String> submitted) {
    return new WhatWasTyped(
        submitted,
        startedAs == null ? null : startedAs.strip(),
        accountId == null ? null : accountId.strip(),
        null,
        null,
        null);
  }

  public static WhatWasTyped theFieldTyped(String field, @Nullable String value) {
    return new WhatWasTyped(
        value == null ? Map.of() : Map.of(field, value), null, null, null, null, null);
  }

  public static WhatWasTyped thePayerStepChosenFor(
      @Nullable String providerObjectId, @Nullable String outcome, @Nullable String card) {
    return new WhatWasTyped(Map.of(), null, null, providerObjectId, outcome, card);
  }

  public String valueOf(String field) {
    String typed = fields.get(field);
    return typed == null ? "" : typed;
  }

  public String valueTypedFor(String startedAs, String field) {
    return startedAs.equals(theWayTheFieldsWereTypedFor) ? valueOf(field) : "";
  }

  public boolean theAccountChosenFor(String startedAs, String accountId) {
    return startedAs.equals(theWayTheFieldsWereTypedFor)
        && accountId.equals(theAccountTheFieldsWereTypedOn);
  }

  public @Nullable String theStepChosenFor(String providerObjectId) {
    return providerObjectId.equals(theObjectAStepWasChosenFor) ? theStepThePayerTook : null;
  }

  public @Nullable String theCardChosenFor(String providerObjectId) {
    return providerObjectId.equals(theObjectAStepWasChosenFor) ? theCardThePayerNamed : null;
  }
}
