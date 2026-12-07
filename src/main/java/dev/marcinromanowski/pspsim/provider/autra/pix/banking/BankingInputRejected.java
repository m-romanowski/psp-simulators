package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import java.io.Serial;

final class BankingInputRejected extends RuntimeException {
  @Serial private static final long serialVersionUID = 1L;

  private final String code;
  private final String detail;

  BankingInputRejected(String code, String message) {
    super(message);
    this.code = code;
    this.detail = message;
  }

  String detail() {
    return detail;
  }

  String code() {
    return code;
  }
}
