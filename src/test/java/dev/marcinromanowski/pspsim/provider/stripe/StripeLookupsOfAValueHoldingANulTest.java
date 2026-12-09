package dev.marcinromanowski.pspsim.provider.stripe;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StripeLookupsOfAValueHoldingANulTest {

  private static final String NUL = String.valueOf((char) 0);

  private static final TestRunId RUN = TestRunId.of("stripe-lookups-of-a-nul");

  private static final StripeAccount ACCOUNT =
      StripeDoubles.account(RUN, "merchant-1", "sk_test_51Simulator", "P3D");

  private final List<String> asked = new ArrayList<>();

  private final StripeCharges charges = recording(StripeCharges.class, Optional.empty());

  private final StripePaymentIntents intents =
      recording(StripePaymentIntents.class, Optional.empty());

  private final StripePaymentMethods methods = recording(StripePaymentMethods.class, List.of());

  private final StripeCustomers customers = recording(StripeCustomers.class, Optional.empty());

  @Test
  void a_charge_or_payment_intent_id_holding_a_nul_names_nothing_and_asks_no_store() {
    for (String held : List.of(NUL, "ch_" + NUL, NUL + "pi_1")) {
      assertThat(StripeChargeLookup.of(charges, RUN, ACCOUNT, held)).isEmpty();
      assertThat(StripeLookup.of(intents, RUN, ACCOUNT, held)).isEmpty();
    }
    assertThat(asked).isEmpty();
  }

  @Test
  void a_charge_or_payment_intent_id_holding_no_nul_is_looked_up() {
    assertThat(StripeChargeLookup.of(charges, RUN, ACCOUNT, "ch_1")).isEmpty();
    assertThat(StripeLookup.of(intents, RUN, ACCOUNT, "pi_1")).isEmpty();
    assertThat(asked).containsExactly("find", "find");
  }

  @Test
  void a_customer_holding_a_nul_lists_no_method_and_asks_no_store() {
    ListPaymentMethods list = new ListPaymentMethods(methods, customers);

    StripeOperationResult listed =
        list.everyMethod(
            StripeForm.of(Map.of(StripeFields.CUSTOMER, List.of("cus_" + NUL))), RUN, ACCOUNT);

    assertThat(listed.outcome()).isEqualTo(ProviderOutcome.SUCCESS);
    assertThat(listed.httpStatus()).isEqualTo(200);
    assertThat(StripeJsonWriter.toText(listed.body()))
        .isEqualTo(
            "{\"object\":\"list\",\"url\":\"/v1/payment_methods\",\"has_more\":false,\"data\":[]}");
    assertThat(asked).isEmpty();
    list.everyMethod(StripeForm.of(Map.of(StripeFields.CUSTOMER, List.of("cus_1"))), RUN, ACCOUNT);
    assertThat(asked).containsExactly("of");
  }

  private <T> T recording(Class<T> store, Object answer) {
    return store.cast(
        Proxy.newProxyInstance(
            store.getClassLoader(),
            new Class<?>[] {store},
            (proxy, method, arguments) -> {
              asked.add(method.getName());
              return answer;
            }));
  }
}
