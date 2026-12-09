package dev.marcinromanowski.pspsim.kernel.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredCard;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredPaymentMethodFixture;
import dev.marcinromanowski.pspsim.kernel.spi.PaymentMethodFixtureGrammar;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class TheValuesAFixtureRowHoldsIntegrationTest extends PostgresBackedTest {

  private static final ProviderId PROVIDER = ProviderId.of("fixture-widths-it");

  private static final TestRunId RUN = TestRunId.of("the-widest-values-a-fixture-row-holds");

  private static final String EMOJI = Character.toString(0x1F600);

  private static final String TOKEN = "token";

  @Autowired private PaymentMethodFixtures fixtures;

  @Autowired private JdbcClient jdbc;

  @BeforeEach
  @AfterEach
  void aRunHoldingNoFixture() {
    fixtures.clearAll(PROVIDER);
  }

  @Test
  void every_identity_column_is_exactly_as_wide_as_the_identity_the_grammar_admits() {
    assertThat(widthOf("simulator_payment_method_fixture", "merchant_id")).isEqualTo(128);
    assertThat(widthOf("simulator_payment_method_fixture", "owner_id")).isEqualTo(128);
    assertThat(widthOf("simulator_payment_method_fixture", "fixture_alias")).isEqualTo(128);
  }

  @Test
  void every_card_descriptor_column_is_exactly_as_wide_as_the_descriptor_a_card_admits() {
    assertThat(widthOf("simulator_payment_method_fixture", "card_brand")).isEqualTo(32);
    assertThat(widthOf("simulator_payment_method_fixture", "card_funding")).isEqualTo(32);
  }

  @Test
  void the_claimed_value_column_is_exactly_as_wide_as_the_provider_native_id_the_grammar_admits() {
    assertThat(widthOf("simulator_payment_method_fixture_claim", "id_value")).isEqualTo(256);
  }

  @Test
  void the_widest_values_counted_in_code_points_are_stored_and_read_back_as_they_were_declared() {
    String widestIdentity = EMOJI.repeat(128);
    String widestDescriptor = EMOJI.repeat(32);
    String widestProviderId = EMOJI.repeat(256);
    NewPaymentMethodFixture declared =
        PaymentMethodFixtureGrammar.fixtureOf(
            PROVIDER,
            RUN,
            new DeclaredPaymentMethodFixture(
                RUN.value(),
                widestIdentity,
                widestIdentity,
                "card",
                widestIdentity,
                new DeclaredCard(widestDescriptor, "1111", 12, 2030, widestDescriptor),
                Map.of(TOKEN, widestProviderId),
                null),
            ObjectOrigin.CONTROL_API);

    Seeding seeding =
        fixtures.seed(declared, PaymentMethodFixturePlan.storingNothingOfItsOwn(), Set.of());

    assertThat(seeding).isInstanceOf(Seeding.Seeded.class);
    assertThat(fixtures.of(PROVIDER, RUN))
        .singleElement()
        .satisfies(
            stored -> {
              assertThat(stored.merchantId()).isEqualTo(widestIdentity);
              assertThat(stored.ownerId()).isEqualTo(widestIdentity);
              assertThat(stored.fixtureAlias()).isEqualTo(widestIdentity);
              assertThat(stored.card()).isNotNull();
              assertThat(stored.card().brand()).isEqualTo(widestDescriptor);
              assertThat(stored.card().funding()).isEqualTo(widestDescriptor);
              assertThat(stored.providerIds()).containsExactly(Map.entry(TOKEN, widestProviderId));
            });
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
