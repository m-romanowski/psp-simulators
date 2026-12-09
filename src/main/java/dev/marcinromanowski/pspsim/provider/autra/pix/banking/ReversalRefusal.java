package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

enum ReversalRefusal {
  ORIGINAL_REQUIRED(
      400,
      "originalBusinessKey, originalReceivedId or originalEndToEnd is required.",
      "The reversal names no original Pix."),
  ORIGINAL_NOT_FOUND(
      404,
      "No received Pix of this account matches the original reference.",
      "The reversal names no received Pix of this account."),
  REFUND_WINDOW_EXPIRED(
      409,
      "A REFUND reversal is accepted for 90 days after the original Pix was paid.",
      "The REFUND window of the original Pix has closed."),
  MED_WINDOW_EXPIRED(
      409,
      "A MED reversal is accepted for 80 days after the original Pix was paid.",
      "The MED window of the original Pix has closed."),
  INVALID_AMOUNT(
      400,
      "The reversals of the original Pix would exceed its amount.",
      "The reversal exceeds what remains of the original Pix."),
  INSUFFICIENT_BALANCE(
      409,
      "The account balance does not cover the reversal amount.",
      "The Banking balance does not cover the reversal.");

  private final int status;
  private final String message;
  private final String subject;

  ReversalRefusal(int status, String message, String subject) {
    this.status = status;
    this.message = message;
    this.subject = subject;
  }

  int status() {
    return status;
  }

  String message() {
    return message;
  }

  String subject() {
    return subject;
  }
}
