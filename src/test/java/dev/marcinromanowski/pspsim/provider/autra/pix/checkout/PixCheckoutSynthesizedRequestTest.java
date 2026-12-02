package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.spi.OriginationRequest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.AutraWiring;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PixCheckoutSynthesizedRequestTest {
  private static final TestRunId RUN = TestRunId.of("autra-synthesized");
  private static final String ACCOUNT = "merchant-1";
  private static final String DOCUMENT = "25055662000190";
  private static final AutraAcquiringAccount ACCOUNT_SNAPSHOT =
      AutraWiring.account(RUN, ACCOUNT, DOCUMENT, Map.of());

  @Test
  void a_pix_started_from_a_screen_is_posted_to_the_pix_checkout_route() {
    AutraApiCall call =
        PixCheckoutOrigination.callOf(
            pixOrigination("99.90", null, null), ACCOUNT_SNAPSHOT, "a-session");

    assertThat(call.method()).isEqualTo("POST");
    assertThat(call.path()).isEqualTo(AutraPixCheckout.CHECKOUT_PATH);
  }

  @Test
  void a_pix_started_from_a_screen_carries_the_four_fields_the_checkout_requires_and_no_card() {
    AutraApiCall call =
        PixCheckoutOrigination.callOf(
            pixOrigination("99.90", null, null), ACCOUNT_SNAPSHOT, "a-session");

    AutraJson.JsonObject body = call.body().orElseThrow();
    assertThat(body.text(AutraFields.TRANSACTIONAL_TOKEN)).contains("a-session");
    assertThat(body.text(AutraFields.DOCUMENT_ID)).contains(DOCUMENT);
    assertThat(body.number(AutraFields.AMOUNT)).contains("99.90");
    assertThat(body.text(AutraFields.CURRENCY)).contains("BRL");
    assertThat(body.has(AutraFields.CARD)).isFalse();
    assertThat(body.has(AutraFields.TRANSACTION_TYPE)).isFalse();
    assertThat(body.has(AutraFields.INSTALLMENTS)).isFalse();
  }

  @Test
  void
      a_pix_started_with_a_description_and_an_order_carries_both_and_one_without_carries_neither() {
    AutraJson.JsonObject both =
        PixCheckoutOrigination.callOf(
                pixOrigination("99.90", "Pedido #1234", "pedido-1"), ACCOUNT_SNAPSHOT, "a-session")
            .body()
            .orElseThrow();
    AutraJson.JsonObject neither =
        PixCheckoutOrigination.callOf(
                pixOrigination("99.90", null, null), ACCOUNT_SNAPSHOT, "a-session")
            .body()
            .orElseThrow();

    assertThat(both.text(AutraFields.DESCRIPTION)).contains("Pedido #1234");
    assertThat(both.text(AutraFields.ORDER_ID)).contains("pedido-1");
    assertThat(neither.has(AutraFields.DESCRIPTION)).isFalse();
    assertThat(neither.has(AutraFields.ORDER_ID)).isFalse();
  }

  private static OriginationRequest pixOrigination(
      String amount, String description, String orderId) {
    Map<String, String> values = new LinkedHashMap<>();
    values.put(AutraFields.AMOUNT, amount);
    values.put(AutraFields.CURRENCY, "BRL");
    if (description != null) {
      values.put(AutraFields.DESCRIPTION, description);
    }
    if (orderId != null) {
      values.put(AutraFields.ORDER_ID, orderId);
    }
    return OriginationRequest.of(
        RUN, ACCOUNT, AutraPixCheckout.origination().name(), values, ObjectOrigin.CONTROL_API);
  }

  @Test
  void a_pix_with_a_non_numeric_amount_keeps_the_request_readable_for_a_field_refusal() {
    AutraJson.JsonObject body =
        PixCheckoutOrigination.callOf(
                pixOrigination("abc", null, null), ACCOUNT_SNAPSHOT, "a-session")
            .body()
            .orElseThrow();
    assertThat(body.text(AutraFields.AMOUNT)).contains("abc");
    assertThat(body.number(AutraFields.AMOUNT)).isEmpty();
  }
}
