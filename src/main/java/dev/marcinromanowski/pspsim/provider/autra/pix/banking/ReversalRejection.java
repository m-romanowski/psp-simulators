package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

enum ReversalRejection {
  SCENARIO_REFUSAL("The reversal was rejected at submission."),
  ABOVE_THE_REMAINING_VALUE("The reversals of the original Pix would exceed its amount."),
  INSUFFICIENT_BALANCE("The account balance does not cover the reversal amount.");

  static final int STATUS = 422;
  static final String CODE = "REVERSAL_REJECTED";

  private final String reason;

  ReversalRejection(String reason) {
    this.reason = reason;
  }

  String reason() {
    return reason;
  }
}
