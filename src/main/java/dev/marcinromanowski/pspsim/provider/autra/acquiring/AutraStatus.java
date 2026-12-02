package dev.marcinromanowski.pspsim.provider.autra.acquiring;

import java.util.List;

public final class AutraStatus {

  private AutraStatus() {}

  public static final String ACCEPTED = "ACCEPTED";

  public static final String PENDING = "PENDING";

  public static final String AUTHORIZED = "AUTHORIZED";

  public static final String SETTLED = "SETTLED";

  public static final String EXPIRED = "EXPIRED";

  public static final String CAPTURED = "CAPTURED";

  public static final String DECLINED = "DECLINED";

  public static final String VOIDED = "VOIDED";

  public static final String PARTIALLY_VOIDED = "PARTIALLY_VOIDED";

  public static final String REFUND_PENDING = "REFUND_PENDING";

  public static final String PARTIAL_REFUND_PENDING = "PARTIAL_REFUND_PENDING";

  public static final String THE_VENDOR_LEAVES_THIS_LIST_OPEN =
      "provider autra publishes its payment statuses as an open set and says so where it publishes"
          + " the widest of the three lists it publishes them in: \"Trate valores desconhecidos"
          + " como \"outro\" (a lista pode crescer)\". This simulator therefore carries a status as"
          + " the text the provider wrote and never as a closed Java enumeration, so a value Autra"
          + " adds after this build is stored, echoed and read back rather than refused at the"
          + " boundary";

  public static final List<String> THE_VALUES_THE_LOOKUP_CALLS_USUAL =
      List.of(
          PENDING,
          ACCEPTED,
          AUTHORIZED,
          "APPROVED",
          CAPTURED,
          VOIDED,
          PARTIALLY_VOIDED,
          REFUND_PENDING,
          PARTIAL_REFUND_PENDING,
          "REFUNDED",
          SETTLED,
          "PAID",
          "FAILED",
          "ERROR",
          EXPIRED,
          DECLINED,
          "NOT_FOUND");

  public static final List<String> THE_PIX_STATE_MACHINE =
      List.of(PENDING, AUTHORIZED, SETTLED, EXPIRED);

  public static final List<String> THE_TERMINAL_PIX_STATES = List.of(SETTLED, EXPIRED);

  public static boolean isATerminalPixState(String status) {
    return THE_TERMINAL_PIX_STATES.contains(status);
  }

  public static boolean isOneTheVendorHasPublished(String status) {
    return THE_VALUES_THE_LOOKUP_CALLS_USUAL.contains(status);
  }

  public static String describedAsTheVendorWouldHaveAReaderTreatIt(String status) {
    return isOneTheVendorHasPublished(status)
        ? "holds " + status
        : "holds "
            + status
            + ", which provider autra publishes nowhere: "
            + THE_VENDOR_LEAVES_THIS_LIST_OPEN;
  }

  public static boolean releasesTheOrderForReuse(String status) {
    return "FAILED".equals(status)
        || "ERROR".equals(status)
        || EXPIRED.equals(status)
        || DECLINED.equals(status);
  }
}
