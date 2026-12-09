package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.RefusalSubject;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class AutraAnswers {

  public static final int OK = 200;

  public static final int BAD_REQUEST = 400;

  public static final int NOT_FOUND = 404;

  public static final int CONFLICT = 409;

  public static final int UNPROCESSABLE = 422;

  private AutraAnswers() {}

  public static AutraOperationResult refusedRequest(String code, String msg) {
    return AutraOperationResult.failed(
        AutraRefusals.theBodyWasRefused(),
        AutraBody.of(BAD_REQUEST, AutraErrors.envelope(code, msg)));
  }

  public static @Nullable AutraOperationResult aNulRefusedIn(
      AutraJson.JsonObject body, List<String> fields) {
    for (String field : fields) {
      Optional<String> sent = AutraJsonFields.textIn(body, field);
      if (sent.isPresent() && !ANulCharacter.isAbsentFrom(sent.get())) {
        return refusedRequest(
            AutraErrors.BAD_REQUEST, field + " must be a string without NUL characters.");
      }
    }
    return null;
  }

  public static AutraOperationResult noSuchMerchant(AutraMerchantNotFound status, String msg) {
    return AutraOperationResult.failed(
        RefusalSubject.noObjectAnsweredTo(AutraFields.DOCUMENT_ID),
        AutraBody.of(
            status.httpStatus(), AutraErrors.envelope(AutraErrors.MERCHANT_NOT_FOUND, msg)));
  }

  public static AutraOperationResult noSuchMerchantOnARead(String msg) {
    return AutraOperationResult.failed(
        RefusalSubject.noObjectAnsweredTo(AutraFields.DOCUMENT_ID),
        AutraBody.of(NOT_FOUND, AutraErrors.envelope(AutraErrors.MERCHANT_NOT_FOUND, msg)));
  }

  public static AutraOperationResult refusedDocument(String msg) {
    return AutraOperationResult.failed(
        RefusalSubject.noObjectAnsweredTo(AutraFields.DOCUMENT_ID),
        AutraBody.of(UNPROCESSABLE, AutraErrors.envelope(AutraErrors.INVALID_DOCUMENT, msg)));
  }

  public static AutraOperationResult noSuchPayment(String msg) {
    return AutraOperationResult.failed(
        RefusalSubject.noObjectAnsweredTo(AutraFields.PAYMENT_ID_LOWERCASE_D),
        AutraBody.of(NOT_FOUND, AutraErrors.envelope(AutraErrors.PAYMENT_NOT_FOUND, msg)));
  }

  public static AutraOperationResult refusedObject(String paymentId, String code, String msg) {
    return AutraOperationResult.failed(
        RefusalSubject.theObject(paymentId),
        AutraBody.of(UNPROCESSABLE, AutraErrors.envelope(code, msg)));
  }

  public static AutraOperationResult tokenNotAvailable(String msg) {
    return AutraOperationResult.failed(
        RefusalSubject.noObjectAnsweredTo(AutraFields.TOKEN_DATA),
        AutraBody.of(UNPROCESSABLE, AutraErrors.envelope(AutraErrors.TOKEN_NOT_AVAILABLE, msg)));
  }

  public static AutraOperationResult orderAlreadyApproved(String msg) {
    return AutraOperationResult.failed(
        AutraRefusals.theOrderIsAlreadyApproved(),
        AutraBody.of(CONFLICT, AutraErrors.envelope(AutraErrors.ORDER_ALREADY_APPROVED, msg)));
  }

  public static AutraOperationResult orderAlreadyHeld(String msg) {
    return AutraOperationResult.failed(
        AutraRefusals.theOrderIsAlreadyHeld(),
        AutraBody.of(CONFLICT, AutraErrors.envelope(AutraErrors.ORDER_ALREADY_PREAUTHORIZED, msg)));
  }
}
