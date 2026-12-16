package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AutraIncubatingFeatureConstraintIntegrationTest extends PostgresBackedTest {
  private static final Pattern A_QUOTED_NAME = Pattern.compile("'([^']*)'");
  @Autowired private JdbcTemplate jdbc;

  @Test
  void the_store_admits_exactly_the_features_this_simulator_incubates() {
    String definition =
        jdbc.queryForObject(
            "select pg_get_constraintdef(c.oid) from pg_constraint c join pg_class t on t.oid ="
                + " c.conrelid join pg_namespace n on n.oid = t.relnamespace where t.relname ="
                + " 'autra_merchant' and n.nspname = current_schema() and c.conname ="
                + " 'autra_merchant_incubating'",
            String.class);
    List<String> admitted = new ArrayList<>();
    Matcher named = A_QUOTED_NAME.matcher(String.valueOf(definition));
    while (named.find()) {
      admitted.add(named.group(1));
    }

    assertThat(admitted)
        .as(
            "a feature is added to or retired from %s only by a migration that changes"
                + " autra_merchant_incubating, so a stored name always reads back as a constant",
            AutraIncubatingFeature.class.getSimpleName())
        .containsExactlyInAnyOrderElementsOf(
            Arrays.stream(AutraIncubatingFeature.values()).map(Enum::name).toList());
  }
}
