package dev.marcinromanowski.pspsim.kernel.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.money.Amount;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ANulInAScenarioRuleTest {

  private static final String NUL = String.valueOf((char) 0);

  private static final ProviderId PROVIDER = ProviderId.of("aprovider");

  private static final TestRunId RUN = TestRunId.of("a-nul-in-a-scenario-rule");

  @Test
  void a_match_value_holding_a_nul_is_refused_by_the_property_that_carried_it() {
    Map<String, ThrowingCallable> holding = new LinkedHashMap<>();
    holding.put("match.merchantId", () -> matching("m" + NUL, null, null, null, null, null));
    holding.put("match.orderId", () -> matching(null, NUL, null, null, null, null));
    holding.put("match.providerObjectId", () -> matching(null, null, "p" + NUL, null, null, null));
    holding.put("match.customerId", () -> matching(null, null, null, NUL + "c", null, null));
    holding.put("match.paymentMethodId", () -> matching(null, null, null, null, "pm" + NUL, null));
    holding.put("match.amount", () -> matching(null, null, null, null, null, "10" + NUL));
    holding.put(
        "match.currency",
        () -> new ScenarioMatch(null, null, null, null, null, null, NUL, null, null, Map.of()));
    holding.put(
        "match.operation",
        () -> new ScenarioMatch(null, null, null, null, null, null, null, NUL, null, Map.of()));
    holding.put(
        "match.eventType",
        () -> new ScenarioMatch(null, null, null, null, null, null, null, null, NUL, Map.of()));

    holding.forEach(
        (property, matched) ->
            assertThatThrownBy(matched)
                .as(property)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                    property
                        + " contains a NUL character (U+0000), and no PostgreSQL text column this simulator keeps a value in can hold one"));
    assertThat(matching("m", "o", "p", "c", "pm", "10.00").merchantId()).isEqualTo("m");
  }

  @Test
  void a_story_name_or_state_holding_a_nul_is_refused_by_the_property_that_carried_it() {
    Map<String, ThrowingCallable> holding = new LinkedHashMap<>();
    holding.put("story", () -> new ScenarioStory("s" + NUL, StoryKeying.FLOW, null, null));
    holding.put("whenState", () -> new ScenarioStory("s", StoryKeying.FLOW, NUL, null));
    holding.put("thenState", () -> new ScenarioStory("s", StoryKeying.FLOW, null, "b" + NUL));

    holding.forEach(
        (property, told) ->
            assertThatThrownBy(told)
                .as(property)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                    property
                        + " contains a NUL character (U+0000), and no PostgreSQL text column this simulator keeps a value in can hold one"));
    assertThat(new ScenarioStory("s", StoryKeying.FLOW, "a", "b").name()).isEqualTo("s");
  }

  @Test
  void a_scenario_id_holding_a_nul_finds_no_rule_removes_none_and_asks_no_store() {
    List<String> asked = new ArrayList<>();
    ScenarioRules rules =
        (ScenarioRules)
            Proxy.newProxyInstance(
                ScenarioRules.class.getClassLoader(),
                new Class<?>[] {ScenarioRules.class},
                (proxy, method, arguments) -> {
                  asked.add(method.getName());
                  return method.getReturnType() == boolean.class ? true : Optional.empty();
                });

    for (String scenarioId : List.of(NUL, "scn" + NUL + "_1", "scn_1" + NUL)) {
      assertThat(TheRuleAScenarioIdNames.find(rules, PROVIDER, RUN, scenarioId)).isEmpty();
      assertThat(TheRuleAScenarioIdNames.remove(rules, PROVIDER, RUN, scenarioId)).isFalse();
    }
    assertThat(asked).isEmpty();
    assertThat(TheRuleAScenarioIdNames.remove(rules, PROVIDER, RUN, "scn_1")).isTrue();
    TheRuleAScenarioIdNames.find(rules, PROVIDER, RUN, "scn_1");
    assertThat(asked).containsExactly("remove", "find");
  }

  @Test
  void a_scenario_id_without_a_nul_finds_and_removes_only_the_rule_the_store_holds_under_it() {
    ScenarioRules rules = new InMemoryScenarioRules();
    ScenarioRule held =
        rules.add(
            new NewScenarioRule(
                PROVIDER,
                RUN,
                0,
                ScenarioMatch.anyRequest(),
                new ScenarioAction.FixedSuccess(),
                null));

    assertThat(held.scenarioId()).isEqualTo("scn_1");
    assertThat(TheRuleAScenarioIdNames.find(rules, PROVIDER, RUN, "scn_1")).contains(held);
    assertThat(TheRuleAScenarioIdNames.remove(rules, PROVIDER, RUN, "scn_2")).isFalse();
    assertThat(TheRuleAScenarioIdNames.remove(rules, PROVIDER, RUN, "scn_1")).isTrue();
    assertThat(TheRuleAScenarioIdNames.find(rules, PROVIDER, RUN, "scn_1")).isEmpty();
  }

  private static ScenarioMatch matching(
      @Nullable String merchantId,
      @Nullable String orderId,
      @Nullable String providerObjectId,
      @Nullable String customerId,
      @Nullable String paymentMethodId,
      @Nullable String amount) {
    return new ScenarioMatch(
        merchantId,
        orderId,
        providerObjectId,
        customerId,
        paymentMethodId,
        amount == null ? null : Amount.of(amount),
        null,
        null,
        null,
        Map.of());
  }
}
