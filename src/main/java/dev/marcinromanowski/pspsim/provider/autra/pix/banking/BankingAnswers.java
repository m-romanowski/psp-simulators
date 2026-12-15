package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BankingAnswers {
  private BankingAnswers() {}

  static AutraOperationResult noAccount() {
    return refused(
        404,
        "ACCOUNT_NOT_FOUND",
        "Account not found.",
        RefusalSubject.noObjectAnsweredTo("accountId"));
  }

  static AutraOperationResult badRequest(String message) {
    return refused(
        400,
        "BAD_REQUEST",
        message,
        RefusalSubject.noObjectWasNamed("The Pix key request is invalid."));
  }

  static AutraOperationResult refusedSetup(String code, String message) {
    return refused(
        400,
        code,
        message,
        RefusalSubject.noObjectWasNamed("The webhook subscription is invalid."));
  }

  static AutraOperationResult noReversal() {
    return refused(
        404, "REVERSAL_NOT_FOUND", "Reversal not found.", RefusalSubject.noObjectAnsweredTo("id"));
  }

  static AutraOperationResult noCharge() {
    return refused(
        404, "CHARGE_NOT_FOUND", "Charge not found.", RefusalSubject.noObjectAnsweredTo("id"));
  }

  static AutraOperationResult unsupportedType() {
    return refused(
        400,
        "INVALID_KEY_TYPE",
        "This simulator supports only EVP keys.",
        RefusalSubject.noObjectWasNamed(
            "The simulator does not support the requested Pix key type."));
  }

  static AutraOperationResult unauthenticated() {
    return AutraOperationResult.failed(
        RefusalSubject.noObjectWasNamed("The Banking request carries no valid bearer token."),
        AutraBody.of(
            401,
            AutraJson.object(
                Map.of(
                    "errors",
                    AutraJson.array(
                        List.of(
                            AutraJson.object(
                                Map.of(
                                    "msg",
                                    AutraJson.text("Invalid or expired bearer token.")))))))));
  }

  static String inItsOwnWords(AutraOperationResult refused) {
    return "Autra Banking answered HTTP "
        + refused.body().httpStatus()
        + ": "
        + refused.body().text();
  }

  static AutraOperationResult refused(
      int status, String code, String message, RefusalSubject subject) {
    return AutraOperationResult.failed(subject, error(status, code, message));
  }

  static AutraBody error(int status, String code, String message) {
    Map<String, AutraJson> error = new LinkedHashMap<>();
    error.put("code", AutraJson.text(code));
    error.put("msg", AutraJson.text(message));
    return AutraBody.of(
        status,
        AutraJson.object(Map.of("errors", AutraJson.array(List.of(AutraJson.object(error))))));
  }
}
