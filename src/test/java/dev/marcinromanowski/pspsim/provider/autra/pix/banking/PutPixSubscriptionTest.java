package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PutPixSubscriptionTest {
  private static final TestRunId RUN = TestRunId.of("banking-subscription");
  private static final String ACCOUNT = "merchant";
  private static final String TENANT = "00000000-0000-0000-0000-000000000001";
  private static final String ID = "00112233-4455-6677-8899-aabbccddeeff";
  private static final String SECRET = "s".repeat(32);
  private static final String URL = "https://merchant.example/callback";
  private static final Instant NOW = Instant.parse("2026-12-03T11:00:00.123456789Z");
  private static final AutraCallContext CONTEXT =
      new AutraCallContext(RUN, ACCOUNT, NOW, ObjectOrigin.PROVIDER_API);
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixKeys keys = mock(PixKeys.class);
  private final PixSubscriptions subscriptions = mock(PixSubscriptions.class);
  private final PixBankingSecrets secrets = mock(PixBankingSecrets.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          keys,
          subscriptions,
          secrets,
          ids,
          units,
          mock(PixCharges.class),
          mock(KeyedExchangeLog.class),
          "http://simulator.test",
          mock(PixChargePage.class),
          new ScenarioEngine(new InMemoryScenarioRules()),
          mock(PixReceipts.class),
          mock(WebhookDispatcher.class),
          mock(PixReversals.class));

  @BeforeEach
  void owner() {
    when(accounts.lock(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    ID, TENANT, "12345678000190", "owner-0001", Set.of())));
  }

  @Test
  void a_new_subscription_defaults_filters_enabled_and_auth_and_uses_the_locked_tenant_and_clock() {
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(secrets.reuseOrReplace(RUN, ACCOUNT, null)).thenReturn(SECRET);
    AutraOperationResult result = put("{\"url\":\"" + URL + "\"}");
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields())
        .containsExactlyInAnyOrderEntriesOf(
            Map.ofEntries(
                Map.entry("id", List.of(ID)),
                Map.entry("tenantId", List.of(TENANT)),
                Map.entry("domain", List.of("pix-payments")),
                Map.entry("url", List.of(URL)),
                Map.entry("secret", List.of(SECRET)),
                Map.entry("eventTypes", List.of("*")),
                Map.entry("enabled", List.of("true")),
                Map.entry("auth.type", List.of("NONE")),
                Map.entry("createdAt", List.of(NOW.truncatedTo(ChronoUnit.MICROS).toString())),
                Map.entry("updatedAt", List.of(NOW.truncatedTo(ChronoUnit.MICROS).toString())),
                Map.entry("_secretShownOnce", List.of("true"))));
    assertThat(result.providerObjectId()).isNull();
    verify(subscriptions)
        .save(
            RUN,
            ACCOUNT,
            new PixSubscription(
                ID,
                TENANT,
                URL,
                List.of("*"),
                true,
                NOW.truncatedTo(ChronoUnit.MICROS),
                NOW.truncatedTo(ChronoUnit.MICROS)));
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void replacement_preserves_identity_and_creation_but_replaces_url_filters_enabled_and_secret() {
    filtering();
    Instant created = NOW.minusSeconds(30).truncatedTo(ChronoUnit.MICROS);
    when(subscriptions.find(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixSubscription(
                    ID, TENANT, "https://old.example", List.of("*"), true, created, created)));
    when(secrets.reuseOrReplace(RUN, ACCOUNT, SECRET)).thenReturn(SECRET);
    AutraOperationResult result =
        put(
            "{\"url\":\""
                + URL
                + "\",\"secret\":\""
                + SECRET
                + "\",\"eventTypes\":[\"pix_payment.received\",\"pix_reversal.completed\",\"pix_payment.received\"],\"enabled\":false,\"auth\":{\"type\":\"NONE\"}}");
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields())
        .containsEntry("createdAt", List.of(created.toString()))
        .containsEntry("enabled", List.of("false"));
    verify(subscriptions)
        .save(
            RUN,
            ACCOUNT,
            new PixSubscription(
                ID,
                TENANT,
                URL,
                List.of("pix_payment.received", "pix_reversal.completed", "pix_payment.received"),
                false,
                created,
                NOW.truncatedTo(ChronoUnit.MICROS)));
    verifyNoInteractions(ids);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://127.0.0.1:8080/hooks",
        "HTTP://merchant.example/callback",
        "HTTPS://merchant.example/callback"
      })
  void a_local_receiver_may_subscribe_over_http_as_well_as_https(String url) {
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(secrets.reuseOrReplace(RUN, ACCOUNT, null)).thenReturn(SECRET);
    AutraOperationResult result = put("{\"url\":\"" + url + "\"}");
    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields()).containsEntry("url", List.of(url));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "[]",
        "[\"*\"]",
        "[\"pix_payment.completed\",\"pix_payment.failed\",\"pix_payment.rejected\",\"pix_payment.error\"]"
      })
  void empty_wildcard_and_terminal_filters_are_accepted(String filter) {
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(secrets.reuseOrReplace(RUN, ACCOUNT, null)).thenReturn(SECRET);
    assertThat(
            put("{\"url\":\"" + URL + "\",\"eventTypes\":" + filter + ",\"enabled\":true}")
                .body()
                .httpStatus())
        .isEqualTo(200);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
      { | BAD_REQUEST
      [] | BAD_REQUEST
      {} | INVALID_URL
      {"url":null} | INVALID_URL
      {"url":12} | INVALID_URL
      {"url":"ftp://merchant.example"} | INVALID_URL
      {"url":"https:///no-host"} | INVALID_URL
      {"url":"https://user@merchant.example"} | INVALID_URL
      {"url":"http:///no-host"} | INVALID_URL
      {"url":"http://user@merchant.example"} | INVALID_URL
      {"url":"https://bad host"} | INVALID_URL
      {"url":"https://merchant.example","extra":true} | BAD_REQUEST
      {"url":"https://merchant.example","secret":null} | BAD_REQUEST
      {"url":"https://merchant.example","secret":12} | BAD_REQUEST
      {"url":"https://merchant.example","secret":"sssssssssssssssssssssssssssssss"} | SECRET_TOO_SHORT
      {"url":"https://merchant.example","secret":"ssssssssssssssssssssssssssssssss\\u0000"} | BAD_REQUEST
      {"url":"https://merchant.example/a\\u0000b"} | INVALID_URL
      {"url":"https://merchant.example","eventTypes":null} | INVALID_EVENT_TYPE
      {"url":"https://merchant.example","eventTypes":"*"} | INVALID_EVENT_TYPE
      {"url":"https://merchant.example","eventTypes":[null]} | INVALID_EVENT_TYPE
      {"url":"https://merchant.example","eventTypes":[true]} | INVALID_EVENT_TYPE
      {"url":"https://merchant.example","eventTypes":["pix_payment.*"]} | INVALID_EVENT_TYPE
      {"url":"https://merchant.example","eventTypes":["acquiring.payout"]} | INVALID_EVENT_TYPE
      {"url":"https://merchant.example","enabled":null} | BAD_REQUEST
      {"url":"https://merchant.example","enabled":"true"} | BAD_REQUEST
      {"url":"https://merchant.example","auth":null} | UNSUPPORTED_AUTH
      {"url":"https://merchant.example","auth":true} | UNSUPPORTED_AUTH
      {"url":"https://merchant.example","auth":{}} | UNSUPPORTED_AUTH
      {"url":"https://merchant.example","auth":{"type":"BASIC"}} | UNSUPPORTED_AUTH
      {"url":"https://merchant.example","auth":{"type":"NONE","token":"synthetic"}} | UNSUPPORTED_AUTH
      """)
  void refused_setup_has_no_state_or_secret_side_effect(String body, String code) {
    AutraOperationResult result = put(body);
    assertThat(result.body().httpStatus()).isEqualTo(400);
    assertThat(result.body().fields()).containsEntry("errors.code", List.of(code));
    assertThat(result.refusal()).isNotNull();
    verifyNoInteractions(subscriptions, secrets, ids);
  }

  @ParameterizedTest
  @ValueSource(strings = {"[\"pix_reversal.completed\"]", "[\"*\",\"pix_reversal.completed\"]"})
  void naming_the_reversal_event_is_refused_until_the_incubated_filter_is_listed(String filter) {
    AutraOperationResult result = put("{\"url\":\"" + URL + "\",\"eventTypes\":" + filter + "}");

    assertThat(result.body().httpStatus()).isEqualTo(400);
    assertThat(result.body().fields())
        .containsEntry("errors.code", List.of("INVALID_EVENT_TYPE"))
        .containsEntry(
            "errors.msg",
            List.of(
                "pix_reversal.completed cannot be subscribed to by name yet. Subscribe with * to"
                    + " receive it."));
    verifyNoInteractions(subscriptions, secrets, ids);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "[\"pix_reversal.received\"]",
        "[\"*\",\"pix_reversal.received\"]",
        "[\"pix_reversal.received\",\"pix_reversal.completed\"]"
      })
  void naming_the_return_credited_event_is_refused_until_the_incubated_filter_is_listed(
      String filter) {
    AutraOperationResult result = put("{\"url\":\"" + URL + "\",\"eventTypes\":" + filter + "}");

    assertThat(result.body().httpStatus()).isEqualTo(400);
    assertThat(result.body().fields())
        .containsEntry("errors.code", List.of("INVALID_EVENT_TYPE"))
        .containsEntry(
            "errors.msg",
            List.of(
                "pix_reversal.received cannot be subscribed to by name yet. Subscribe with * to"
                    + " receive it."));
    verifyNoInteractions(subscriptions, secrets, ids);
  }

  @Test
  void with_the_incubated_filter_listed_the_return_credited_event_is_subscribed_by_name() {
    filtering();
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(secrets.reuseOrReplace(RUN, ACCOUNT, null)).thenReturn(SECRET);

    AutraOperationResult result =
        put(
            "{\"url\":\""
                + URL
                + "\",\"eventTypes\":[\"pix_reversal.received\",\"pix_reversal.completed\"]}");

    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields())
        .containsEntry("eventTypes", List.of("pix_reversal.received", "pix_reversal.completed"));
  }

  @Test
  void with_the_incubated_filter_listed_the_reversal_event_is_subscribed_by_name() {
    filtering();
    when(ids.hex(32)).thenReturn("00112233445566778899aabbccddeeff");
    when(secrets.reuseOrReplace(RUN, ACCOUNT, null)).thenReturn(SECRET);

    AutraOperationResult result =
        put("{\"url\":\"" + URL + "\",\"eventTypes\":[\"pix_reversal.completed\"]}");

    assertThat(result.body().httpStatus()).isEqualTo(200);
    assertThat(result.body().fields())
        .containsEntry("eventTypes", List.of("pix_reversal.completed"));
  }

  @Test
  void ownership_precedes_domain_and_body_validation_and_wrong_domain_changes_nothing() {
    when(accounts.lock(RUN, ACCOUNT)).thenReturn(Optional.empty());
    assertThat(banking.putSubscription(call("{"), "unknown", CONTEXT).body().httpStatus())
        .isEqualTo(404);
    when(accounts.lock(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    ID, TENANT, "12345678000190", "owner-0001", Set.of())));
    assertThat(banking.putSubscription(call("{"), "unknown", CONTEXT).body().fields())
        .containsEntry("errors.code", List.of("UNSUPPORTED_DOMAIN"));
    verifyNoInteractions(subscriptions, secrets, ids);
  }

  @Test
  void runtime_and_reset_include_subscriptions_as_well_as_keys() {
    assertThat(banking.hasRuntime(RUN, ACCOUNT)).isFalse();
    when(subscriptions.find(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(new PixSubscription(ID, TENANT, URL, List.of("*"), false, NOW, NOW)));
    assertThat(banking.hasRuntime(RUN, ACCOUNT)).isTrue();
    when(keys.hasKeys(RUN, ACCOUNT)).thenReturn(true);
    assertThat(banking.hasRuntime(RUN, ACCOUNT)).isTrue();
    when(keys.clear(RUN)).thenReturn(2);
    when(subscriptions.clear(RUN)).thenReturn(1);
    when(keys.clearAll()).thenReturn(4);
    when(subscriptions.clearAll()).thenReturn(3);
    assertThat(banking.clear(RUN)).isEqualTo(3);
    assertThat(banking.clearAll()).isEqualTo(7);
  }

  @Test
  void subscription_owns_an_immutable_filter_snapshot() {
    List<String> filters = new ArrayList<>(List.of("*"));
    PixSubscription subscription = new PixSubscription(ID, TENANT, URL, filters, true, NOW, NOW);
    filters.clear();
    assertThat(subscription.eventTypes()).containsExactly("*");
  }

  private void filtering() {
    when(accounts.lock(RUN, ACCOUNT))
        .thenReturn(
            Optional.of(
                new PixBankingAccounts.Account(
                    ID,
                    TENANT,
                    "12345678000190",
                    "owner-0001",
                    Set.of(AutraIncubatingFeature.REVERSAL_EVENT_FILTER))));
  }

  private AutraOperationResult put(String body) {
    return banking.putSubscription(call(body), "pix-payments", CONTEXT);
  }

  private static AutraApiCall call(String body) {
    return AutraApiCall.of("PUT", "/v1/banking/webhooks/pix-payments", Map.of(), Map.of(), body);
  }
}
