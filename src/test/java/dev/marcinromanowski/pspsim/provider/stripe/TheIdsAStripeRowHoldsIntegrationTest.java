package dev.marcinromanowski.pspsim.provider.stripe;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class TheIdsAStripeRowHoldsIntegrationTest extends PostgresBackedTest {

  private static final TestRunId RUN = TestRunId.of("the-widest-ids-a-stripe-row-holds");

  private static final String EMOJI = Character.toString(0x1F600);

  private static final Instant AT = Instant.parse("2026-12-08T12:00:00Z");

  @Autowired private StripeCustomers customers;

  @Autowired private JdbcClient jdbc;

  @BeforeEach
  @AfterEach
  void aRunHoldingNoCustomer() {
    customers.clear(RUN);
  }

  @Test
  void every_customer_id_column_is_exactly_as_wide_as_the_customer_id_stripe_admits() {
    assertThat(widthOf("stripe_customer", "customer_id")).isEqualTo(128);
    assertThat(widthOf("stripe_payment_method", "customer_id")).isEqualTo(128);
    assertThat(widthOf("stripe_setup_intent", "customer_id")).isEqualTo(128);
    assertThat(widthOf("stripe_ephemeral_key", "customer_id")).isEqualTo(128);
    assertThat(widthOf("stripe_payment_intent", "customer")).isEqualTo(128);
  }

  @Test
  void every_payment_method_id_column_is_exactly_as_wide_as_the_payment_method_id_stripe_admits() {
    assertThat(widthOf("stripe_payment_method", "payment_method_id")).isEqualTo(128);
    assertThat(widthOf("stripe_payment_intent", "payment_method")).isEqualTo(128);
    assertThat(widthOf("stripe_charge", "payment_method")).isEqualTo(128);
  }

  @Test
  void the_widest_customer_id_counted_in_code_points_is_admitted_stored_and_read_back() {
    String widest = EMOJI.repeat(128);

    assertThat(StripeStoredParameters.refusalOf(StripeFields.CUSTOMER, widest)).isNull();
    assertThat(
            customers.insertIfAbsent(
                new StripeCustomer(
                    RUN, widest, "account-1", null, null, ObjectOrigin.CONTROL_API, AT, AT)))
        .isTrue();

    assertThat(customers.find(RUN, widest))
        .hasValueSatisfying(stored -> assertThat(stored.customerId()).isEqualTo(widest));
  }

  private @Nullable Integer widthOf(String table, String column) {
    return jdbc.sql(
            "select character_maximum_length from information_schema.columns"
                + " where table_schema = current_schema()"
                + " and table_name = ? and column_name = ?")
        .param(table)
        .param(column)
        .query(Integer.class)
        .single();
  }
}
