package dev.marcinromanowski.pspsim.provider.worldline;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class TheMerchantIdAWorldlineRowHoldsIntegrationTest extends PostgresBackedTest {

  private static final TestRunId RUN = TestRunId.of("the-widest-merchant-a-worldline-row-holds");

  private static final String ACCOUNT = "account-1";

  private static final String EMOJI = Character.toString(0x1F600);

  @Autowired private WorldlineMerchants merchants;

  @Autowired private JdbcClient jdbc;

  @BeforeEach
  @AfterEach
  void aRunHoldingNoMerchant() {
    merchants.remove(RUN, ACCOUNT);
  }

  @Test
  void every_merchant_id_column_is_exactly_as_wide_as_the_merchant_id_a_configuration_admits() {
    assertThat(widthOf("worldline_merchant", "merchant_id")).isEqualTo(128);
    assertThat(widthOf("worldline_hosted_tokenization", "merchant_id")).isEqualTo(128);
    assertThat(widthOf("worldline_payment", "merchant_id")).isEqualTo(128);
  }

  @Test
  void the_widest_merchant_id_counted_in_code_points_is_admitted_stored_and_read_back() {
    String widest = EMOJI.repeat(128);

    merchants.merge(RUN, List.of(WorldlineDoubles.merchant(RUN, ACCOUNT, widest)));

    assertThat(merchants.find(RUN, ACCOUNT))
        .hasValueSatisfying(stored -> assertThat(stored.merchantId()).isEqualTo(widest));
    assertThat(merchants.ofTheRunHolding(RUN, widest)).isPresent();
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
