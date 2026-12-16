package dev.marcinromanowski.pspsim.provider.autra;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionOutcome;
import dev.marcinromanowski.pspsim.kernel.spi.HostedCompletionRequest;
import dev.marcinromanowski.pspsim.kernel.spi.PayerOutcome;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.LocalMerchantServer;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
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

class AutraBankingSetupStepsIntegrationTest extends PostgresBackedTest {
  private static final TestRunId RUN = TestRunId.of("autra-banking-setup-steps-it");
  private static final String MERCHANT = "merchant";
  private static final String UNSIGNED = "unsigned";
  private static final String ACQUIRER = "acquirer";
  private static final String CLIENT = "synthetic-steps-client";
  private static final String UNSIGNED_CLIENT = "synthetic-steps-unsigned-client";
  private static final String ACQUIRING_CLIENT = "synthetic-steps-acquiring-client";
  private static final String CLIENT_SECRET = "synthetic-steps-secret";
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String UNSIGNED_BANK = "550e8400-e29b-41d4-a716-446655440001";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String UNSIGNED_TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c5";
  private static final String CONFIGURED_SECRET = "configured-steps-webhook-secret-0123456789";
  private static final String THE_SCREEN = "/ui/x/autra/pix-banking";
  private static final String NOW = "2026-12-08T10:00:00Z";
  private static final String NO_SECRET_IS_ACTIVE =
      "No signing secret is active for this account, and this step never generates one, because"
          + " a generated secret would be shown nowhere. Set webhookSecret on the account on the"
          + " Configuration screen, or subscribe with PUT /v1/banking/webhooks/pix-payments"
          + " through Autra's Banking API, which answers the secret it generates once.";

  @LocalServerPort private int port;
  @Autowired private ObjectMapper json;
  @Autowired private AutraProvider provider;
  @Autowired private AuditTrail trail;
  private RestClient http;
  private final HttpClient wire =
      HttpClient.newBuilder()
          .cookieHandler(new CookieManager())
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();
  private final List<String> everythingAnswered = new ArrayList<>();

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
                            UNSIGNED,
                            "configuration",
                            Map.of(
                                "clientId",
                                UNSIGNED_CLIENT,
                                "clientSecret",
                                CLIENT_SECRET,
                                "bankingAccountUuid",
                                UNSIGNED_BANK,
                                "tenantId",
                                UNSIGNED_TENANT,
                                "documentId",
                                AutraBankingOwners.documentOf(UNSIGNED_BANK),
                                "ownerId",
                                "owner-0001")),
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
    assertThat(configured.getStatusCode().value()).as("%s", configured.getBody()).isEqualTo(200);
  }

  @AfterEach
  void reset() {
    http.post()
        .uri("/__simulator/autra/reset")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", RUN.value(), "scope", "TEST_RUN"))
        .retrieve()
        .toBodilessEntity();
    for (String account : List.of(MERCHANT, UNSIGNED, ACQUIRER)) {
      http.delete()
          .uri("/__simulator/autra/config/accounts/" + account + "?testRunId=" + RUN.value())
          .retrieve()
          .toBodilessEntity();
    }
  }

  @Test
  void both_steps_through_the_control_route_set_up_an_account_whose_payment_is_delivered_signed() {
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      ResponseEntity<String> keyed = step(MERCHANT, "pix-key", null);
      assertThat(keyed.getStatusCode().value()).isEqualTo(200);
      JsonNode afterTheKey = json.readTree(keyed.getBody());
      assertThat(afterTheKey.get("accountId").stringValue()).isEqualTo(MERCHANT);
      assertThat(stateOf(afterTheKey, 0)).isEqualTo("DONE");
      assertThat(stateOf(afterTheKey, 1)).isEqualTo("TO_DO");
      String key = factOf(afterTheKey, 0, "value");

      ResponseEntity<String> subscribed =
          step(MERCHANT, "pix-webhook", Map.of("url", endpoint.url(), "eventTypes", "*"));
      assertThat(subscribed.getStatusCode().value()).isEqualTo(200);
      JsonNode afterTheWebhook = json.readTree(subscribed.getBody());
      assertThat(factOf(afterTheWebhook, 1, "url")).isEqualTo(endpoint.url());
      assertThat(factOf(afterTheWebhook, 1, "eventTypes")).isEqualTo("*");
      assertThat(factOf(afterTheWebhook, 1, "signing secret"))
          .isEqualTo("active, the configured webhookSecret");

      JsonNode read = json.readTree(setupOf(MERCHANT).getBody());
      assertThat(stateOf(read, 0)).isEqualTo("DONE");
      assertThat(stateOf(read, 1)).isEqualTo("DONE");
      assertThat(read).isEqualTo(afterTheWebhook);

      String delivered = aPaymentReceivedUnder(key, endpoint);
      assertThat(endpoint.received().getFirst().header("X-Autra-Signature"))
          .containsExactly(
              AutraWebhookSecret.signatureOf(CONFIGURED_SECRET, delivered.getBytes(UTF_8)));
    }
    assertThat(audit())
        .contains("/__simulator/autra/accounts/merchant/setup/pix-key")
        .contains("/__simulator/autra/accounts/merchant/setup/pix-webhook")
        .doesNotContain(CONFIGURED_SECRET);
    assertThat(everythingAnswered)
        .allSatisfy(body -> assertThat(body).doesNotContain(CONFIGURED_SECRET));
  }

  @Test
  void both_steps_through_the_screen_set_up_an_account_whose_payment_is_delivered_signed() {
    try (LocalMerchantServer endpoint = new LocalMerchantServer()) {
      HttpResponse<String> keyed = post(aStepOf(MERCHANT, "pix-key", Map.of()));
      assertThat(keyed.statusCode()).isEqualTo(302);
      assertThat(where(keyed)).endsWith(THE_SCREEN + "?provider=autra&testRunId=" + RUN.value());
      assertThat(follow(keyed))
          .contains("<div class=\"done\" role=\"status\">")
          .contains("The provider performed setup step pix-key for account merchant.");

      HttpResponse<String> subscribed =
          post(aStepOf(MERCHANT, "pix-webhook", Map.of("url", endpoint.url(), "eventTypes", "")));
      assertThat(subscribed.statusCode()).isEqualTo(302);
      String screen = follow(subscribed);
      assertThat(screen)
          .contains("The provider performed setup step pix-webhook for account merchant.")
          .contains("value=\"" + endpoint.url() + "\"")
          .contains("active, the configured webhookSecret");

      JsonNode read = json.readTree(setupOf(MERCHANT).getBody());
      assertThat(stateOf(read, 0)).isEqualTo("DONE");
      assertThat(stateOf(read, 1)).isEqualTo("DONE");
      assertThat(factOf(read, 1, "eventTypes")).isEqualTo("*");
      assertThat(factOf(read, 1, "enabled")).isEqualTo("true");

      String delivered = aPaymentReceivedUnder(factOf(read, 0, "value"), endpoint);
      assertThat(endpoint.received().getFirst().header("X-Autra-Signature"))
          .containsExactly(
              AutraWebhookSecret.signatureOf(CONFIGURED_SECRET, delivered.getBytes(UTF_8)));
    }
    assertThat(audit()).contains("/ui/accounts/setup").doesNotContain(CONFIGURED_SECRET);
    assertThat(everythingAnswered)
        .allSatisfy(body -> assertThat(body).doesNotContain(CONFIGURED_SECRET));
  }

  @Test
  void a_subscription_with_no_secret_to_keep_is_refused_by_either_way_and_changes_nothing() {
    String before = setupOf(UNSIGNED).getBody();

    ResponseEntity<String> refused =
        step(UNSIGNED, "pix-webhook", Map.of("url", "https://merchant.example/pix"));
    assertThat(refused.getStatusCode().value()).isEqualTo(422);
    assertThat(json.readTree(refused.getBody()).get("message").stringValue())
        .isEqualTo(NO_SECRET_IS_ACTIVE);

    HttpResponse<String> drawnBack =
        post(aStepOf(UNSIGNED, "pix-webhook", Map.of("url", "https://merchant.example/typed")));
    assertThat(drawnBack.statusCode()).isEqualTo(302);
    assertThat(where(drawnBack)).endsWith(THE_SCREEN + "?provider=autra&testRunId=" + RUN.value());
    String screen = follow(drawnBack);
    assertThat(screen)
        .contains("<div class=\"refusal\">")
        .contains("No signing secret is active for this account")
        .contains("value=\"https://merchant.example/typed\"");

    assertThat(setupOf(UNSIGNED).getBody()).isEqualTo(before);
    assertThat(stateOf(json.readTree(before), 1)).isEqualTo("TO_DO");
    assertThat(factsAnswered(json.readTree(before), 1)).isZero();
    assertThat(json.readTree(before).get("steps").get(1).get("summary").stringValue())
        .endsWith(
            "A PUT that leaves secret out signs with a secret it generates and answers once.");
    assertThat(
            json.readTree(audit())
                .valueStream()
                .filter(row -> row.get("status").asInt() == 422)
                .map(row -> row.get("path").stringValue())
                .toList())
        .containsExactlyInAnyOrder(
            "/__simulator/autra/accounts/unsigned/setup/pix-webhook", "/ui/accounts/setup");
  }

  @Test
  void the_provider_refuses_in_its_own_words_and_the_core_answers_what_it_cannot_find() {
    ResponseEntity<String> acquiring = step(ACQUIRER, "pix-key", null);
    assertThat(acquiring.getStatusCode().value()).isEqualTo(422);
    assertThat(messageOf(acquiring))
        .isEqualTo(
            "Pix Banking is not configured on this account. It names no bankingAccountUuid and"
                + " tenantId, so there is no Pix key or webhook subscription to set up.");

    ResponseEntity<String> aSecret =
        step(
            MERCHANT,
            "pix-webhook",
            Map.of("url", "https://merchant.example/pix", "secret", "s".repeat(32)));
    assertThat(aSecret.getStatusCode().value()).isEqualTo(422);
    assertThat(messageOf(aSecret))
        .startsWith(
            "The pix-webhook step takes url, eventTypes, enabled and auth, and never a secret");

    ResponseEntity<String> aBadUrl =
        step(MERCHANT, "pix-webhook", Map.of("url", "ftp://x.example"));
    assertThat(aBadUrl.getStatusCode().value()).isEqualTo(422);
    assertThat(messageOf(aBadUrl))
        .isEqualTo(
            "Autra Banking answered HTTP 400: {\"errors\":[{\"code\":\"INVALID_URL\",\"msg\":\"A"
                + " valid HTTP or HTTPS URL is required.\"}]}");

    ResponseEntity<String> noSuchStep = step(MERCHANT, "pix-keys", null);
    assertThat(noSuchStep.getStatusCode().value()).isEqualTo(404);
    assertThat(messageOf(noSuchStep))
        .isEqualTo(
            "Autra's Pix Banking setup has no step under that key. Its steps are pix-key, which"
                + " creates an EVP key, and pix-webhook, which subscribes to the Pix webhook.");

    assertThat(step(MERCHANT + "-nobody", "pix-key", null).getStatusCode().value()).isEqualTo(404);
    assertThat(stepOf("grow", MERCHANT, "pix-key", RUN.value()).getStatusCode().value())
        .isEqualTo(404);
    assertThat(stepOf("nobody", MERCHANT, "pix-key", RUN.value()).getStatusCode().value())
        .isEqualTo(404);
    assertThat(stepOf("autra", MERCHANT, "pix-key", "not a run").getStatusCode().value())
        .isEqualTo(400);

    JsonNode read = json.readTree(setupOf(MERCHANT).getBody());
    assertThat(stateOf(read, 0)).isEqualTo("TO_DO");
    assertThat(stateOf(read, 1)).isEqualTo("TO_DO");
  }

  @Test
  void
      a_number_or_boolean_field_reaches_the_provider_as_its_text_and_null_object_or_array_is_400() {
    String notEvp =
        "Autra Banking answered HTTP 400: {\"errors\":[{\"code\":\"INVALID_KEY_TYPE\",\"msg\":\"This"
            + " simulator supports only EVP keys.\"}]}";
    for (String body : List.of("{\"type\":1}", "{\"type\":true}")) {
      ResponseEntity<String> coerced = rawStep("pix-key", body);
      assertThat(coerced.getStatusCode().value()).as(body).isEqualTo(422);
      assertThat(messageOf(coerced)).as(body).isEqualTo(notEvp);
    }
    for (String body : List.of("{\"type\":null}", "{\"type\":{}}", "{\"type\":[]}")) {
      assertThat(rawStep("pix-key", body).getStatusCode().value()).as(body).isEqualTo(400);
    }
    assertThat(stateOf(json.readTree(setupOf(MERCHANT).getBody()), 0)).isEqualTo("TO_DO");
  }

  private ResponseEntity<String> rawStep(String step, String body) {
    ResponseEntity<String> answered =
        http.post()
            .uri(
                "/__simulator/autra/accounts/"
                    + MERCHANT
                    + "/setup/"
                    + step
                    + "?testRunId="
                    + RUN.value())
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .onStatus(status -> true, (sent, received) -> {})
            .toEntity(String.class);
    everythingAnswered.add(String.valueOf(answered.getBody()));
    return answered;
  }

  @Test
  void a_nul_in_a_step_or_a_field_key_is_judged_by_the_provider_and_recorded_as_written() {
    String onlyTheType =
        "Autra Banking answered HTTP 400: {\"errors\":[{\"code\":\"BAD_REQUEST\",\"msg\":\"This"
            + " simulator accepts only the type field.\"}]}";
    ResponseEntity<String> aKeyField = step(MERCHANT, "pix-key", Map.of("t\u0000ype", "EVP"));
    assertThat(aKeyField.getStatusCode().value()).isEqualTo(422);
    assertThat(messageOf(aKeyField)).isEqualTo(onlyTheType);

    String aStep = follow(post(aStepOf(MERCHANT, "pix\u0000key", Map.of())));
    assertThat(aStep)
        .contains("<div class=\"refusal\">")
        .contains("Pix Banking setup has no step under that key.");
    String aFormField = follow(post(aStepOf(MERCHANT, "pix-key", Map.of("t\u0000ype", "EVP"))));
    assertThat(aFormField)
        .contains("<div class=\"refusal\">")
        .contains("This simulator accepts only the type field.");

    ResponseEntity<String> aStepInTheUrl =
        http.post()
            .uri(
                URI.create(
                    "http://localhost:"
                        + port
                        + "/__simulator/autra/accounts/merchant/setup/pix%00key?testRunId="
                        + RUN.value()))
            .retrieve()
            .onStatus(status -> true, (sent, received) -> {})
            .toEntity(String.class);
    assertThat(aStepInTheUrl.getStatusCode().value()).isEqualTo(400);

    assertThat(trail.of(ProviderId.of("autra"), RUN))
        .filteredOn(row -> String.valueOf(row.path()).contains("setup"))
        .extracting(
            AuditRecord::path,
            AuditRecord::httpStatus,
            row -> row.sanitizedBody().get("step"),
            row -> row.sanitizedBody().get("fieldsSupplied"))
        .containsExactly(
            tuple(
                "/__simulator/autra/accounts/merchant/setup/pix-key",
                422,
                List.of("pix-key"),
                List.of("t\u0000ype")),
            tuple("/ui/accounts/setup", 404, List.of("pix\u0000key"), null),
            tuple("/ui/accounts/setup", 422, List.of("pix-key"), List.of("t\u0000ype")));
    JsonNode read = json.readTree(setupOf(MERCHANT).getBody());
    assertThat(stateOf(read, 0)).isEqualTo("TO_DO");
  }

  private String aPaymentReceivedUnder(String key, LocalMerchantServer endpoint) {
    String bearer = token();
    String charge =
        http.post()
            .uri("/v1/banking/pix/charges/immediate")
            .header(TestRunHeader.NAME, RUN.value())
            .header("Authorization", "Bearer " + bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                "{\"accountUuid\":\""
                    + BANK
                    + "\",\"pixKey\":\""
                    + key
                    + "\",\"amount\":20.00,\"expirationSeconds\":60,"
                    + "\"idempotencyKey\":\"ABCDEFGHIJKLMNOPQRSTUVWXYZ\"}")
            .retrieve()
            .body(String.class);
    String id =
        AutraJsonReader.objectIn(String.valueOf(charge)).orElseThrow().text("id").orElseThrow();
    assertThat(
            provider.complete(
                new HostedCompletionRequest(
                    RUN,
                    "pix-banking:charge:"
                        + encoded(MERCHANT)
                        + ":"
                        + encoded(BANK)
                        + ":"
                        + encoded(id),
                    PayerOutcome.PAID,
                    null,
                    ObjectOrigin.CONTROL_API)))
        .isInstanceOf(HostedCompletionOutcome.Completed.class);
    assertThat(endpoint.received()).hasSize(1);
    return endpoint.received().getFirst().body();
  }

  private ResponseEntity<String> step(
      String account, String step, @Nullable Map<String, String> fields) {
    ResponseEntity<String> answered =
        fields == null
            ? stepOf("autra", account, step, RUN.value())
            : http.post()
                .uri(
                    "/__simulator/autra/accounts/"
                        + account
                        + "/setup/"
                        + step
                        + "?testRunId="
                        + RUN.value())
                .contentType(MediaType.APPLICATION_JSON)
                .body(fields)
                .retrieve()
                .onStatus(status -> true, (sent, received) -> {})
                .toEntity(String.class);
    everythingAnswered.add(String.valueOf(answered.getBody()));
    return answered;
  }

  private ResponseEntity<String> stepOf(String provider, String account, String step, String run) {
    return http.post()
        .uri(
            "/__simulator/"
                + provider
                + "/accounts/"
                + account
                + "/setup/"
                + step
                + "?testRunId="
                + URLEncoder.encode(run, UTF_8))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> setupOf(String account) {
    ResponseEntity<String> read =
        http.get()
            .uri("/__simulator/autra/accounts/" + account + "/setup?testRunId=" + RUN.value())
            .retrieve()
            .onStatus(status -> true, (sent, received) -> {})
            .toEntity(String.class);
    everythingAnswered.add(String.valueOf(read.getBody()));
    return read;
  }

  private String audit() {
    return String.valueOf(
        http.get()
            .uri("/__simulator/autra/audit?testRunId=" + RUN.value())
            .retrieve()
            .body(String.class));
  }

  private Map<String, String> aStepOf(String account, String step, Map<String, String> fields) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("provider", "autra");
    form.put("testRunId", RUN.value());
    form.put("accountId", account);
    form.put("step", step);
    form.put("returnTo", THE_SCREEN);
    fields.forEach((name, value) -> form.put("field." + name, value));
    return form;
  }

  private HttpResponse<String> post(Map<String, String> form) {
    List<String> pairs = new ArrayList<>();
    form.forEach(
        (name, value) ->
            pairs.add(URLEncoder.encode(name, UTF_8) + "=" + URLEncoder.encode(value, UTF_8)));
    HttpResponse<String> answered =
        send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/ui/accounts/setup"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(String.join("&", pairs)))
                .build());
    everythingAnswered.add(answered.body());
    everythingAnswered.add(answered.headers().map().toString());
    return answered;
  }

  private String follow(HttpResponse<String> answered) {
    String screen =
        send(HttpRequest.newBuilder(URI.create("http://localhost:" + port).resolve(where(answered)))
                .GET()
                .build())
            .body();
    everythingAnswered.add(screen);
    return screen;
  }

  private static String where(HttpResponse<String> answered) {
    return answered.headers().firstValue("location").orElseThrow();
  }

  private HttpResponse<String> send(HttpRequest request) {
    try {
      return wire.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private String token() {
    return AutraJsonReader.objectIn(
            String.valueOf(
                http.post()
                    .uri("/v1/oauth/token?grant_type=client_credentials")
                    .header(TestRunHeader.NAME, RUN.value())
                    .header("Authorization", AutraWire.basic(CLIENT, CLIENT_SECRET))
                    .retrieve()
                    .body(String.class)))
        .orElseThrow()
        .text("accessToken")
        .orElseThrow();
  }

  private String messageOf(ResponseEntity<String> answered) {
    return json.readTree(answered.getBody()).get("message").stringValue();
  }

  private static String stateOf(JsonNode setup, int step) {
    return setup.get("steps").get(step).get("state").stringValue();
  }

  private static int factsAnswered(JsonNode setup, int step) {
    return setup.get("steps").get(step).get("rows").size();
  }

  private static String factOf(JsonNode setup, int step, String name) {
    return setup
        .get("steps")
        .get(step)
        .get("rows")
        .get(0)
        .get("facts")
        .valueStream()
        .filter(fact -> name.equals(fact.get("name").stringValue()))
        .map(fact -> fact.get("value").stringValue())
        .findFirst()
        .orElseThrow();
  }

  private static String encoded(String part) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(part.getBytes(UTF_8));
  }
}
