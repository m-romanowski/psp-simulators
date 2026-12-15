package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class AutraBankingSetupIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-banking-setup-it");
  private static final String MERCHANT = "merchant";
  private static final String ACQUIRER = "acquirer";
  private static final String CLIENT = "synthetic-setup-client";
  private static final String ACQUIRING_CLIENT = "synthetic-setup-acquiring-client";
  private static final String CLIENT_SECRET = "synthetic-setup-secret";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String CONFIGURED_SECRET = "configured-setup-webhook-secret-0123456789";
  private static final String EXPLICIT_SECRET = "explicit-setup-webhook-secret-9876543210xyz";
  private static final String TARGET = "https://merchant.example/pix-payments";
  private static final String THE_SCREEN = "/ui/x/autra/pix-banking";
  private static final String NOW = "2026-12-08T10:00:00Z";
  private static final String STEP_1 = "Step 1. Make sure your account has an active Pix key";
  private static final String STEP_2 = "Step 2. Subscribe to the Pix webhook";

  @LocalServerPort private int port;
  @Autowired private ObjectMapper json;
  private RestClient http;

  @BeforeEach
  void configure() {
    http = RestClient.create("http://localhost:" + port);
    ResponseEntity<String> configured =
        http.put()
            .uri("/__simulator/autra/config")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                Map.of(
                    "testRunId",
                    RUN.value(),
                    "clock",
                    Map.of("fixedNow", NOW),
                    "accounts",
                    List.of(
                        Map.of(
                            "accountId",
                            MERCHANT,
                            "configuration",
                            Map.of(
                                "clientId",
                                CLIENT,
                                "clientSecret",
                                CLIENT_SECRET,
                                "bankingAccountUuid",
                                BANK,
                                "tenantId",
                                TENANT,
                                "documentId",
                                AutraBankingOwners.documentOf(BANK),
                                "ownerId",
                                "owner-0001",
                                "webhookSecret",
                                CONFIGURED_SECRET)),
                        Map.of(
                            "accountId",
                            ACQUIRER,
                            "configuration",
                            Map.of(
                                "clientId",
                                ACQUIRING_CLIENT,
                                "clientSecret",
                                CLIENT_SECRET,
                                "documentId",
                                "25055662000190")))))
            .retrieve()
            .onStatus(status -> true, (sent, received) -> {})
            .toEntity(String.class);
    assertThat(configured.getStatusCode().value()).isEqualTo(200);
  }

  @AfterEach
  void reset() {
    http.post()
        .uri("/__simulator/autra/reset")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", RUN.value(), "scope", "TEST_RUN"))
        .retrieve()
        .toBodilessEntity();
    http.delete()
        .uri("/__simulator/autra/config/accounts/" + MERCHANT + "?testRunId=" + RUN.value())
        .retrieve()
        .toBodilessEntity();
    http.delete()
        .uri("/__simulator/autra/config/accounts/" + ACQUIRER + "?testRunId=" + RUN.value())
        .retrieve()
        .toBodilessEntity();
  }

  @Test
  void an_account_nothing_was_set_up_on_reads_both_steps_to_do() {
    ResponseEntity<String> read = setupOf("autra", MERCHANT);

    assertThat(read.getStatusCode().value()).isEqualTo(200);
    JsonNode setup = json.readTree(read.getBody());
    assertThat(setup.get("accountId").stringValue()).isEqualTo(MERCHANT);
    assertThat(setup.get("summary").stringValue())
        .isEqualTo(
            "Steps 1 and 2 of Autra's Pix Banking guide for Banking account "
                + BANK
                + ", each done once, through Autra's Banking API or as a setup step this"
                + " simulator performs.");
    assertThat(setup.get("steps").size()).isEqualTo(2);
    JsonNode keys = setup.get("steps").get(0);
    assertThat(keys.get("title").stringValue()).isEqualTo(STEP_1);
    assertThat(keys.get("state").stringValue()).isEqualTo("TO_DO");
    assertThat(keys.get("summary").stringValue())
        .isEqualTo(
            "The account has no ACTIVE key. POST /v1/banking/accounts/"
                + BANK
                + "/pix-keys with {\"type\":\"EVP\"} creates one.");
    assertThat(keys.get("rows").size()).isZero();
    JsonNode subscription = setup.get("steps").get(1);
    assertThat(subscription.get("title").stringValue()).isEqualTo(STEP_2);
    assertThat(subscription.get("state").stringValue()).isEqualTo("TO_DO");
    assertThat(subscription.get("summary").stringValue())
        .isEqualTo(
            "Not subscribed, so a received payment is delivered nowhere. PUT"
                + " /v1/banking/webhooks/pix-payments subscribes. A PUT that leaves secret out"
                + " signs with the configured webhookSecret.");
    assertThat(read.getBody()).doesNotContain(CONFIGURED_SECRET);
  }

  @Test
  void an_account_without_banking_reads_as_banking_not_configured_and_an_unknown_one_is_404() {
    ResponseEntity<String> acquiring = setupOf("autra", ACQUIRER);

    assertThat(acquiring.getStatusCode().value()).isEqualTo(200);
    JsonNode setup = json.readTree(acquiring.getBody());
    assertThat(setup.get("summary").stringValue())
        .isEqualTo(
            "Pix Banking is not configured on this account. It names no bankingAccountUuid and"
                + " tenantId, so there is no Pix key or webhook subscription to set up.");
    assertThat(setup.get("steps").size()).isZero();

    ResponseEntity<String> nobody = setupOf("autra", "nobody");
    assertThat(nobody.getStatusCode().value()).isEqualTo(404);
    assertThat(json.readTree(nobody.getBody()).get("message").stringValue())
        .isEqualTo(
            "This run holds no one-time setup for that account: the provider declares none, or"
                + " the run configures no such account.");
    assertThat(setupOf("grow", MERCHANT).getStatusCode().value()).isEqualTo(404);
    assertThat(setupOf("nobody", MERCHANT).getStatusCode().value()).isEqualTo(404);
  }

  @Test
  void the_setup_an_app_did_through_the_api_reads_back_without_the_secret_it_chose() {
    String bearer = token();
    String key = createKey(bearer);
    ResponseEntity<String> subscribed =
        http.put()
            .uri("/v1/banking/webhooks/pix-payments")
            .header(TestRunHeader.NAME, RUN.value())
            .header("Authorization", "Bearer " + bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("url", TARGET, "eventTypes", List.of("*"), "secret", EXPLICIT_SECRET))
            .retrieve()
            .toEntity(String.class);
    assertThat(subscribed.getBody())
        .as("the provider API answers the secret once, which is Autra's own contract")
        .contains(EXPLICIT_SECRET);

    ResponseEntity<String> read = setupOf("autra", MERCHANT);
    String screen =
        http.get()
            .uri(THE_SCREEN + "?testRunId=" + RUN.value())
            .retrieve()
            .toEntity(String.class)
            .getBody();

    JsonNode steps = json.readTree(read.getBody()).get("steps");
    assertThat(steps.get(0).get("state").stringValue()).isEqualTo("DONE");
    assertThat(factsOf(steps.get(0).get("rows").get(0)))
        .containsExactly(
            Map.entry("value", key),
            Map.entry("type", "EVP"),
            Map.entry("status", "ACTIVE"),
            Map.entry("createdAt", NOW));
    assertThat(steps.get(1).get("state").stringValue()).isEqualTo("DONE");
    assertThat(steps.get(1).get("summary").stringValue())
        .isEqualTo("Subscribed. A received payment is delivered to the url below.");
    List<Map.Entry<String, String>> subscription = factsOf(steps.get(1).get("rows").get(0));
    assertThat(subscription)
        .containsExactly(
            Map.entry("url", TARGET),
            Map.entry("eventTypes", "*"),
            Map.entry("enabled", "true"),
            Map.entry("createdAt", NOW),
            Map.entry("updatedAt", NOW),
            Map.entry("signing secret", "active, set by a subscription PUT"));
    assertThat(read.getBody()).doesNotContain(EXPLICIT_SECRET).doesNotContain(CONFIGURED_SECRET);

    assertThat(screen)
        .contains("<h2>Pix Banking setup</h2>")
        .contains(STEP_1)
        .contains(STEP_2)
        .contains("<dd class=\"id\">" + key + "</dd>")
        .contains("<dd class=\"id\">" + TARGET + "</dd>")
        .contains("active, set by a subscription PUT")
        .contains(
            "Pix Banking is not configured on this account. It names no bankingAccountUuid and"
                + " tenantId, so there is no Pix key or webhook subscription to set up.")
        .contains("value=\"" + key + "\"")
        .contains("label=\"merchant: ACTIVE EVP key of " + BANK + ", created " + NOW + "\"");
    assertThat(screen)
        .as("the screen shows that a secret is active and where it came from, never its value")
        .doesNotContain(EXPLICIT_SECRET)
        .doesNotContain(CONFIGURED_SECRET);
  }

  private ResponseEntity<String> setupOf(String provider, String account) {
    return http.get()
        .uri(
            "/__simulator/" + provider + "/accounts/" + account + "/setup?testRunId=" + RUN.value())
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private String token() {
    return AutraJsonReader.objectIn(
            String.valueOf(
                http.post()
                    .uri("/v1/oauth/token?grant_type=client_credentials")
                    .header(TestRunHeader.NAME, RUN.value())
                    .header("Authorization", AutraWire.basic(CLIENT, CLIENT_SECRET))
                    .retrieve()
                    .toEntity(String.class)
                    .getBody()))
        .orElseThrow()
        .text("accessToken")
        .orElseThrow();
  }

  private String createKey(String bearer) {
    return AutraJsonReader.objectIn(
            String.valueOf(
                http.post()
                    .uri("/v1/banking/accounts/" + BANK + "/pix-keys")
                    .header(TestRunHeader.NAME, RUN.value())
                    .header("Authorization", "Bearer " + bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("type", "EVP"))
                    .retrieve()
                    .toEntity(String.class)
                    .getBody()))
        .orElseThrow()
        .text("value")
        .orElseThrow();
  }

  private static List<Map.Entry<String, String>> factsOf(JsonNode row) {
    return row.get("facts")
        .valueStream()
        .map(fact -> Map.entry(fact.get("name").stringValue(), fact.get("value").stringValue()))
        .toList();
  }
}
