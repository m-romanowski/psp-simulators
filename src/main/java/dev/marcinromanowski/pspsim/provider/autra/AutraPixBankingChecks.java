package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckJson;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckRequest;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckResponse;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckTransport;
import dev.marcinromanowski.pspsim.kernel.smoke.ContractCheck;
import dev.marcinromanowski.pspsim.kernel.smoke.ContractExpectation;
import dev.marcinromanowski.pspsim.kernel.smoke.DeclaredCheck;
import dev.marcinromanowski.pspsim.kernel.smoke.MalformedVendorSampleException;
import dev.marcinromanowski.pspsim.kernel.smoke.Observed;
import dev.marcinromanowski.pspsim.kernel.smoke.VendorSample;
import dev.marcinromanowski.pspsim.kernel.smoke.VendorSamples;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.AutraPixBanking;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class AutraPixBankingChecks {

  static final String THE_KEY_IS_ACTIVE = "POST /v1/banking/accounts/{accountId}/pix-keys";

  static final String THE_CHARGE_IS_PAID =
      "POST /v1/banking/pix/charges/immediate paid through its qrCode";

  static final String THE_REFUND_COMPLETES = "POST /v1/banking/pix/reversals";

  static final String THE_REFUND_WINDOW_CLOSES =
      "POST /v1/banking/pix/reversals 91 days after the payment";

  static final String THE_ACQUIRING_SECRET = "the acquiring webhook secret";

  static final String ANOTHER_SECRET = "another secret";

  static final String THE_ACCOUNT = "550e8400-e29b-41d4-a716-446655440000";

  static final String THE_RECEIVER = "http://127.0.0.1:1/smoke";

  static final String THE_ORDER = "EMOB0000000000000000000000000123";

  static final String THE_REFUND = "refund-order-123";

  static final String THE_PAYMENT_MOMENT = "2026-11-26T15:04:05Z";

  static final String PAST_THE_REFUND_WINDOW = "P91D";

  private static final String ACCOUNT = "merchant-1";

  private static final String DOCUMENT = "25055662000190";

  private static final String OWNER = "smoke-owner";

  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";

  private static final String THE_AMOUNT = "20.00";

  private static final int SECRET_LENGTH = 24;

  private static final String SIGNATURE = "X-Autra-Signature";

  private static final String ACTIVE = "ACTIVE";

  private static final String WEBHOOK = "webhook.";

  private static final List<String> THE_EVENT_FIELDS_OBSERVED =
      List.of("eventType", "status", "amount", "operationData.txId", "operationData.entryMode");

  private static final List<String> THE_REFUND_FIELDS_OBSERVED = List.of("eventType", "status");

  private static final String THE_REFUND_EVENT = "pix_reversal.completed";

  private static final String WEBHOOKS = "/__simulator/autra/webhooks";

  private static final String RESET = "/__simulator/autra/reset";

  private static final String CONFIG = "/__simulator/autra/config";

  private static final Pattern THE_PAY_FORM = Pattern.compile("<form[^>]*action=\"([^\"]*)\"");

  private final CheckJson json;
  private final IdGenerator ids;
  private final VendorSamples autra;

  AutraPixBankingChecks(CheckJson json, IdGenerator ids, VendorSamples autra) {
    this.json = json;
    this.ids = ids;
    this.autra = autra;
  }

  List<ContractCheck> all() {
    return List.of(activeKey(), paidCharge(), completedRefund(), closedRefundWindow());
  }

  private ContractCheck activeKey() {
    VendorSample published = autra.sample("pix-key-active");
    return DeclaredCheck.applying(
        AutraCompatibilityChecks.AUTRA,
        THE_KEY_IS_ACTIVE,
        published.provenance(),
        List.of(
            new ContractExpectation("type", published.json("/type")),
            new ContractExpectation("status", published.json("/status")),
            new ContractExpectation("listed.status", published.json("/status"))),
        transport ->
            leavingNothingBehind(
                transport,
                () -> {
                  Merchant merchant = prepare(transport);
                  String bearer = aBearerToken(transport, merchant);
                  Map<String, String> read = new LinkedHashMap<>();
                  transport.send(bearing(aKeyList(), bearer));
                  CheckResponse created = aCreatedKey(transport, bearer);
                  Observed.put(read, "type", json.at(created.body(), "/type"));
                  Observed.put(read, "status", json.at(created.body(), "/status"));
                  CheckResponse listed = transport.send(bearing(aKeyList(), bearer));
                  Observed.put(
                      read,
                      "listed.status",
                      theListedStatusOf(listed.body(), json.at(created.body(), "/value")));
                  return read;
                }));
  }

  private ContractCheck paidCharge() {
    VendorSample secret = autra.sample("pix-subscription-secret");
    VendorSample request = autra.sample("pix-charge-request");
    VendorSample status = autra.sample("pix-charge-status");
    VendorSample event = autra.sample("pix-payment-received");
    VendorSample signature = autra.sample("pix-payments-webhook-signature");
    List<ContractExpectation> expected = new ArrayList<>();
    expected.add(new ContractExpectation("subscription.secret", secret.rule("secret")));
    expected.add(new ContractExpectation("charge.status", status.rule("unpaid")));
    expected.add(new ContractExpectation("charge.txId", request.json("/idempotencyKey")));
    expected.add(new ContractExpectation("paid.status", status.rule("paid")));
    for (String field : THE_EVENT_FIELDS_OBSERVED) {
      expected.add(
          new ContractExpectation(WEBHOOK + field, event.json("/" + field.replace('.', '/'))));
    }
    expected.add(
        new ContractExpectation(
            WEBHOOK + "signature.prefix",
            signature.rule(SIGNATURE).map(AutraCompatibilityChecks::prefixOf)));
    return DeclaredCheck.applying(
        AutraCompatibilityChecks.AUTRA,
        THE_CHARGE_IS_PAID,
        request.provenance(),
        expected,
        transport ->
            leavingNothingBehind(
                transport,
                () -> {
                  Map<String, String> read = new LinkedHashMap<>();
                  aPaidCharge(transport, prepare(transport), read);
                  return read;
                }));
  }

  private ContractCheck completedRefund() {
    VendorSample published = autra.sample("pix-reversal-completed");
    String amount =
        aRefundThePaymentCovers(published.provenance().sample(), published.json("/amount").value());
    List<ContractExpectation> expected = new ArrayList<>();
    expected.add(new ContractExpectation("reversal.status", published.json("/status")));
    for (String field : THE_REFUND_FIELDS_OBSERVED) {
      expected.add(new ContractExpectation(WEBHOOK + field, published.json("/" + field)));
    }
    return DeclaredCheck.applying(
        AutraCompatibilityChecks.AUTRA,
        THE_REFUND_COMPLETES,
        published.provenance(),
        expected,
        transport ->
            leavingNothingBehind(
                transport,
                () -> {
                  Paid paid = aPaidCharge(transport, prepare(transport), new LinkedHashMap<>());
                  String endToEnd = paid.endToEnd();
                  Map<String, String> read = new LinkedHashMap<>();
                  if (endToEnd != null) {
                    refunded(transport, paid.bearer(), endToEnd, amount, read);
                  }
                  return read;
                }));
  }

  private void refunded(
      CheckTransport transport,
      String bearer,
      String endToEnd,
      String amount,
      Map<String, String> read) {
    String reversal =
        json.at(transport.send(bearing(aRefundOf(endToEnd, amount), bearer)).body(), "/id");
    if (reversal != null) {
      CheckResponse settled =
          transport.send(
              bearing(
                  CheckRequest.get(AutraPixBanking.REVERSAL_PATH.replace("{id}", reversal)),
                  bearer));
      Observed.put(read, "reversal.status", json.at(settled.body(), "/status"));
      String deliveries = transport.send(CheckRequest.get(WEBHOOKS)).body();
      Integer delivered = theDeliveryOfTheRefund(deliveries, amount);
      if (delivered != null) {
        for (String field : THE_REFUND_FIELDS_OBSERVED) {
          Observed.put(
              read,
              WEBHOOK + field,
              json.at(deliveries, "/" + delivered + "/payload/" + field + "/0"));
        }
      }
    }
  }

  private ContractCheck closedRefundWindow() {
    VendorSample published = autra.sample("pix-reversal-window-expired");
    return DeclaredCheck.applying(
        AutraCompatibilityChecks.AUTRA,
        THE_REFUND_WINDOW_CLOSES,
        published.provenance(),
        List.of(
            new ContractExpectation("httpStatus", published.rule("httpStatus")),
            new ContractExpectation("errors.code", published.rule("errors.code"))),
        transport ->
            leavingNothingBehind(
                transport,
                () -> {
                  Merchant merchant = prepare(transport);
                  transport.send(
                      CheckRequest.json(
                          "PUT",
                          CONFIG,
                          "{\"clock\":{\"fixedNow\":\"" + THE_PAYMENT_MOMENT + "\"}}"));
                  String endToEnd =
                      aPaidCharge(transport, merchant, new LinkedHashMap<>()).endToEnd();
                  Map<String, String> read = new LinkedHashMap<>();
                  if (endToEnd != null) {
                    refusedLate(transport, merchant, endToEnd, read);
                  }
                  return read;
                }));
  }

  private void refusedLate(
      CheckTransport transport, Merchant merchant, String endToEnd, Map<String, String> read) {
    transport.send(
        CheckRequest.json(
            "POST",
            "/__simulator/autra/clock/advance",
            "{\"advanceBy\":\"" + PAST_THE_REFUND_WINDOW + "\"}"));
    CheckResponse refused =
        transport.send(bearing(aRefundOf(endToEnd, THE_AMOUNT), aBearerToken(transport, merchant)));
    read.put("httpStatus", String.valueOf(refused.status()));
    Observed.put(
        read,
        "errors.code",
        json.at(refused.body(), "/" + AutraFields.ERRORS + "/0/" + AutraFields.CODE));
  }

  record Merchant(String basic, String webhookSecret) {}

  record Paid(String bearer, @Nullable String endToEnd) {}

  private @Nullable String theListedStatusOf(String listing, @Nullable String created) {
    for (int at = 0; json.at(listing, "/items/" + at + "/value") != null; at++) {
      if (Objects.equals(json.at(listing, "/items/" + at + "/value"), created)) {
        return json.at(listing, "/items/" + at + "/status");
      }
    }
    return null;
  }

  private static Map<String, String> leavingNothingBehind(
      CheckTransport transport, Supplier<Map<String, String>> observation) {
    Map<String, String> observed = Map.of();
    Throwable first = null;
    try {
      observed = observation.get();
    } catch (Throwable notObserved) {
      first = notObserved;
    }
    for (CheckRequest undoing :
        List.of(
            CheckRequest.json("POST", RESET, "{\"scope\":\"TEST_RUN\"}"),
            CheckRequest.json("PUT", CONFIG, "{\"clock\":{}}"))) {
      try {
        int status = transport.send(undoing).status();
        if (status / 100 != 2) {
          throw new IllegalStateException(
              "undoing " + undoing.method() + " " + undoing.path() + " answered " + status);
        }
      } catch (Throwable notUndone) {
        if (first == null) {
          first = notUndone;
        } else {
          first.addSuppressed(notUndone);
        }
      }
    }
    if (first instanceof Error error) {
      throw error;
    }
    if (first instanceof RuntimeException failure) {
      throw failure;
    }
    if (first != null) {
      throw new IllegalStateException(first);
    }
    return observed;
  }

  private Paid aPaidCharge(CheckTransport transport, Merchant merchant, Map<String, String> read) {
    String bearer = aBearerToken(transport, merchant);
    String key = aKeyToCharge(transport, bearer);
    CheckResponse subscribed = transport.send(bearing(aSubscription(), bearer));
    Observed.put(
        read,
        "subscription.secret",
        theSecretItSignsWith(json.at(subscribed.body(), "/secret"), merchant.webhookSecret()));
    if (key == null) {
      return new Paid(bearer, null);
    }
    CheckResponse created = transport.send(bearing(aCharge(key), bearer));
    Observed.put(read, "charge.status", json.at(created.body(), "/status"));
    Observed.put(read, "charge.txId", json.at(created.body(), "/txId"));
    String charge = json.at(created.body(), "/id");
    String qrCode = json.at(created.body(), "/qrCode");
    if (charge == null || qrCode == null) {
      return new Paid(bearer, null);
    }
    paidAsThePayerWould(transport, qrCode);
    CheckResponse paid =
        transport.send(
            bearing(CheckRequest.get(AutraPixBanking.CHARGE_PATH.replace("{id}", charge)), bearer));
    Observed.put(read, "paid.status", json.at(paid.body(), "/status"));
    String deliveries = transport.send(CheckRequest.get(WEBHOOKS)).body();
    for (String field : THE_EVENT_FIELDS_OBSERVED) {
      Observed.put(read, WEBHOOK + field, theFirstDelivered(deliveries, field));
    }
    Observed.put(
        read,
        WEBHOOK + "signature.prefix",
        AutraCompatibilityChecks.prefixOf(
            json.at(deliveries, "/0/attempts/0/sentHeaders/" + SIGNATURE + "/0")));
    return new Paid(bearer, theFirstDelivered(deliveries, "endToEnd"));
  }

  private void paidAsThePayerWould(CheckTransport transport, String qrCode) {
    URI scanned = URI.create(qrCode);
    String query = scanned.getRawQuery();
    String opened = query == null ? scanned.getRawPath() : scanned.getRawPath() + "?" + query;
    Matcher form = THE_PAY_FORM.matcher(transport.send(CheckRequest.get(opened)).body());
    if (form.find()) {
      transport.send(CheckRequest.form("POST", form.group(1).replace("&amp;", "&"), Map.of()));
    }
  }

  private @Nullable String aKeyToCharge(CheckTransport transport, String bearer) {
    String listed = transport.send(bearing(aKeyList(), bearer)).body();
    for (int at = 0; json.at(listed, "/items/" + at + "/status") != null; at++) {
      if (ACTIVE.equals(json.at(listed, "/items/" + at + "/status"))) {
        return json.at(listed, "/items/" + at + "/value");
      }
    }
    return json.at(aCreatedKey(transport, bearer).body(), "/value");
  }

  private static CheckResponse aCreatedKey(CheckTransport transport, String bearer) {
    return transport.send(
        bearing(
            CheckRequest.json(
                "POST",
                AutraPixBanking.PIX_KEYS_PATH.replace("{accountId}", THE_ACCOUNT),
                "{\"type\":\"EVP\"}"),
            bearer));
  }

  private static CheckRequest aKeyList() {
    return CheckRequest.get(AutraPixBanking.PIX_KEYS_PATH.replace("{accountId}", THE_ACCOUNT));
  }

  private static CheckRequest aSubscription() {
    return CheckRequest.json(
        "PUT",
        AutraPixBanking.WEBHOOK_PATH.replace("{domain}", "pix-payments"),
        "{\"url\":\"" + THE_RECEIVER + "\",\"eventTypes\":[\"*\"]}");
  }

  private static CheckRequest aCharge(String key) {
    return CheckRequest.json(
        "POST",
        AutraPixBanking.IMMEDIATE_PATH,
        "{\"accountUuid\":\""
            + THE_ACCOUNT
            + "\",\"pixKey\":\""
            + key
            + "\",\"amount\":"
            + THE_AMOUNT
            + ",\"expirationSeconds\":1800,\"idempotencyKey\":\""
            + THE_ORDER
            + "\"}");
  }

  private static CheckRequest aRefundOf(String endToEnd, String amount) {
    return CheckRequest.json(
        "POST",
        AutraPixBanking.REVERSALS_PATH,
        "{\"accountUuid\":\""
            + THE_ACCOUNT
            + "\",\"originalEndToEnd\":\""
            + endToEnd
            + "\",\"amount\":"
            + amount
            + ",\"reason\":\"REFUND\",\"idempotencyKey\":\""
            + THE_REFUND
            + "\"}");
  }

  private @Nullable String theFirstDelivered(String deliveries, String field) {
    return json.at(deliveries, "/0/payload/" + field + "/0");
  }

  static String aRefundThePaymentCovers(String sample, String amount) {
    BigDecimal refunded;
    try {
      refunded = new BigDecimal(amount);
    } catch (NumberFormatException notAnAmount) {
      refunded = BigDecimal.ZERO;
    }
    if (refunded.signum() <= 0 || refunded.compareTo(new BigDecimal(THE_AMOUNT)) > 0) {
      throw new MalformedVendorSampleException(
          sample
              + " refunds "
              + amount
              + ", which the payment of "
              + THE_AMOUNT
              + " the refund check makes cannot cover");
    }
    return amount;
  }

  private @Nullable Integer theDeliveryOfTheRefund(String deliveries, String amount) {
    for (int at = 0; json.at(deliveries, "/" + at + "/payload/eventType/0") != null; at++) {
      if (THE_REFUND_EVENT.equals(json.at(deliveries, "/" + at + "/payload/eventType/0"))
          && THE_ACCOUNT.equals(json.at(deliveries, "/" + at + "/payload/accountUuid/0"))
          && amount.equals(json.at(deliveries, "/" + at + "/payload/amount/0"))) {
        return at;
      }
    }
    return null;
  }

  static @Nullable String theSecretItSignsWith(@Nullable String answered, String acquiring) {
    if (answered == null) {
      return null;
    }
    return answered.equals(acquiring) ? THE_ACQUIRING_SECRET : ANOTHER_SECRET;
  }

  private Merchant prepare(CheckTransport transport) {
    String clientId = "smoke-client-" + ids.hex(SECRET_LENGTH);
    String clientSecret = "smoke-secret-" + ids.hex(SECRET_LENGTH);
    String webhookSecret = "smoke-webhook-secret-" + ids.hex(SECRET_LENGTH);
    transport.send(CheckRequest.json("POST", RESET, "{\"scope\":\"TEST_RUN\"}"));
    transport.send(
        CheckRequest.json(
            "PUT",
            CONFIG,
            "{\"accounts\":[{\"accountId\":\""
                + ACCOUNT
                + "\",\"configuration\":{\""
                + AutraMerchant.CLIENT_ID_PROPERTY
                + "\":\""
                + clientId
                + "\",\""
                + AutraMerchant.CLIENT_SECRET_PROPERTY
                + "\":\""
                + clientSecret
                + "\",\""
                + AutraMerchant.DOCUMENT_ID_PROPERTY
                + "\":\""
                + DOCUMENT
                + "\",\""
                + AutraBankingIdentity.ACCOUNT_UUID
                + "\":\""
                + THE_ACCOUNT
                + "\",\""
                + AutraBankingIdentity.TENANT_ID
                + "\":\""
                + TENANT
                + "\",\""
                + AutraMerchant.OWNER_ID_PROPERTY
                + "\":\""
                + OWNER
                + "\",\""
                + AutraWebhookSecret.SETTING
                + "\":\""
                + webhookSecret
                + "\"}}]}"));
    return new Merchant(AutraCompatibilityChecks.basicOf(clientId, clientSecret), webhookSecret);
  }

  private String aBearerToken(CheckTransport transport, Merchant merchant) {
    CheckResponse minted = transport.send(AutraCompatibilityChecks.aTokenRequest(merchant.basic()));
    return String.valueOf(json.at(minted.body(), "/" + AutraFields.ACCESS_TOKEN));
  }

  private static CheckRequest bearing(CheckRequest request, String bearer) {
    return request.carrying(AutraFields.AUTHORIZATION, AutraFields.BEARER + bearer);
  }
}
