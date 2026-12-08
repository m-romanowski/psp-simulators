package dev.marcinromanowski.pspsim;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.audit.AuditRecord;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredOrigination;
import dev.marcinromanowski.pspsim.kernel.spi.DeclaredRead;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.ResetScope;
import dev.marcinromanowski.pspsim.kernel.spi.RunResets;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NoHandListedCoreRouteAnswersAServerErrorIntegrationTest extends PostgresBackedTest {

  private static final String RUN = "nul-sweep";

  private static final int THE_HAND_LISTED_REQUESTS_THIS_SWEEP_SENDS = 291;

  private static final String ACCOUNT = "merchant-nul";

  private static final String WORLDLINE_TOKEN = "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0";

  private static final String A_BANKING_UUID = "550e8400-e29b-41d4-a716-446655440000";

  private static final KeyPair AZERICARD_KEYS = aKeyPair();

  private static final List<ADeepRun> THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON =
      List.of(
          new ADeepRun(
              "grow",
              Map.of("userId", "u-nul", "pageCode", "p-nul"),
              Map.of(),
              Map.of(),
              List.of("transactionUniqueIdentifier", "transactionGroupIdentifier"),
              Map.of()),
          new ADeepRun(
              "azericard",
              Map.of(
                  "terminalId",
                  "70000001",
                  "apiKey",
                  pem("PUBLIC KEY", AZERICARD_KEYS.getPublic().getEncoded()),
                  "apiSecret",
                  pem("PRIVATE KEY", AZERICARD_KEYS.getPrivate().getEncoded())),
              Map.of("token", "0123456789ABCDEF0123456789AB"),
              Map.of(),
              List.of("ORDER"),
              Map.of()),
          new ADeepRun(
              "tranzila",
              Map.of("terminalName", "myterminal", "appKey", "k-nul", "appSecret", "s-nul"),
              Map.of("token", "T0123456789abcd1111"),
              Map.of("card_number", "4111111111111111"),
              List.of(),
              Map.of()),
          new ADeepRun(
              "worldline",
              Map.of("merchantId", "pspid-nul", "apiKey", "k-nul", "apiSecret", "s-nul"),
              Map.of("token", WORLDLINE_TOKEN),
              Map.of("token", WORLDLINE_TOKEN),
              List.of(),
              Map.of("hostedTokenizationId", "token")),
          new ADeepRun(
              "autra",
              Map.of(
                  "clientId",
                  "c-nul",
                  "clientSecret",
                  "s-nul",
                  "documentId",
                  "25055662000190",
                  "bankingAccountUuid",
                  A_BANKING_UUID,
                  "tenantId",
                  A_BANKING_UUID),
              Map.of("token", "slug-token-abc", "paymentMethodId", "slug-stored-card-xyz"),
              Map.of(),
              List.of("orderId", "idempotencyKey"),
              Map.of()),
          new ADeepRun(
              "stripe",
              Map.of("secretKey", "sk_test_51Nulsweepprobes", "captureWindow", "P3D"),
              Map.of("customerId", "cus_simulated", "paymentMethodId", "pm_card_visa"),
              Map.of(),
              List.of(),
              Map.of()));

  private static final String A_SCREEN_A_FORM_RETURNS_TO = "/ui/dashboard";

  private static final List<String> THE_RUNS_THIS_SWEEP_WRITES_TO =
      List.of(
          "nul-sweep", "nul-sweep-2", "nul-sweep-3", "nul-sweep-4", "nul-sweep-5", "nul-sweep-s");

  private static final int THE_ACCOUNT_COLUMNS_THE_SCHEMA_HOLDS_AT_LEAST = 20;

  private static final String CONTROL = "/__simulator/grow";

  private static final String SELECTED = "provider=grow&testRunId=" + RUN;

  private static final String NUL_IN_A_URL = "%00b";

  private static final String NUL_IN_JSON = "a\\u0000b";

  @LocalServerPort private int port;

  @Autowired private JdbcClient jdbc;

  @Autowired private JsonMapper json;

  @Autowired private AuditTrail trail;

  @Autowired private ProviderRegistry providers;

  @Autowired private RunResets resets;

  private RestClient http;

  private final List<String> sent = new ArrayList<>();

  private final List<String> answeredAServerError = new ArrayList<>();

  private final List<String> drawnElsewhere = new ArrayList<>();

  private final List<String> notPastTheirFirstRefusal = new ArrayList<>();

  private int fresh = 100;

  private final Map<String, Map<String, String>> theValuesTheirRunsWereGiven =
      new LinkedHashMap<>();

  @AfterEach
  void resetEveryRunThisSweepWroteTo() {
    for (SimulatorProvider module : providers.modules()) {
      for (String run : THE_RUNS_THIS_SWEEP_WRITES_TO) {
        resets.ofOne(module, TestRunId.of(run), ResetScope.TEST_RUN);
        trail.clear(module.id(), TestRunId.of(run));
      }
      trail.clear(module.id(), TestRunId.UNKNOWN);
    }
  }

  @BeforeEach
  void configured() {
    http = RestClient.builder().baseUrl("http://localhost:" + port).build();
    for (ADeepRun run : THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON) {
      setUp(
          run.provider() + " configuration",
          json(
              "PUT",
              "/__simulator/" + run.provider() + "/config",
              json.writeValueAsString(
                  Map.of(
                      "testRunId",
                      RUN,
                      "accounts",
                      List.of(Map.of("accountId", ACCOUNT, "configuration", run.configuration())),
                      "webhooks",
                      List.of(Map.of("accountId", ACCOUNT, "url", "http://localhost:1/hook"))))));
      {
        setUp(
            run.provider() + " saved card",
            json(
                "POST",
                "/__simulator/" + run.provider() + "/fixtures/payment-methods",
                json.writeValueAsString(
                    Map.of(
                        "testRunId",
                        RUN,
                        "merchantId",
                        ACCOUNT,
                        "ownerId",
                        "owner-nul",
                        "type",
                        "card",
                        "alias",
                        "saved-for-the-sweep",
                        "card",
                        Map.of(
                            "brand",
                            "visa",
                            "last4",
                            "1111",
                            "expMonth",
                            12,
                            "expYear",
                            2030,
                            "funding",
                            "credit"),
                        "providerIds",
                        run.fixtureProviderIds()))));
      }
    }
    theValuesTheirRunsWereGiven.put("autra", Map.of("pixKey", anActiveAutraPixKey()));
  }

  private String anActiveAutraPixKey() {
    String credentials = Base64.getEncoder().encodeToString("c-nul:s-nul".getBytes(UTF_8));
    String minted =
        setUp(
                "an autra access token",
                http.post()
                    .uri(
                        URI.create(
                            "http://localhost:"
                                + port
                                + "/v1/oauth/token?grant_type=client_credentials"))
                    .header("Authorization", "Basic " + credentials)
                    .retrieve()
                    .onStatus(status -> true, (request, response) -> {})
                    .toEntity(String.class))
            .getBody();
    String key =
        setUp(
                "an autra Pix key",
                http.post()
                    .uri(
                        URI.create(
                            "http://localhost:"
                                + port
                                + "/v1/banking/accounts/"
                                + A_BANKING_UUID
                                + "/pix-keys"))
                    .header(
                        "Authorization",
                        "Bearer " + json.readTree(minted).path("accessToken").asString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"type\":\"EVP\"}")
                    .retrieve()
                    .onStatus(status -> true, (request, response) -> {})
                    .toEntity(String.class))
            .getBody();
    return json.readTree(key).path("value").asString();
  }

  @Test
  void the_sweep_runs_every_way_and_read_a_provider_declares() {
    assertThat(THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON)
        .extracting(ADeepRun::provider)
        .containsExactlyInAnyOrderElementsOf(
            providers.modules().stream().map(module -> module.id().value()).toList());
    for (ADeepRun run : THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON) {
      SimulatorProvider module = theModuleOf(run);
      assertThat(theWaysOf(run, null))
          .as("the ways %s declares, as the sweep reads them", run.provider())
          .extracting(way -> String.valueOf(way.get("startedAs")))
          .containsExactlyInAnyOrderElementsOf(module.originationFields().names());
      assertThat(theReadsOf(run, null))
          .as("the reads %s declares, as the sweep reads them", run.provider())
          .extracting(read -> String.valueOf(read.get("readNamed")))
          .containsExactlyInAnyOrderElementsOf(module.reads().names());
    }
  }

  private SimulatorProvider theModuleOf(ADeepRun run) {
    return providers.modules().stream()
        .filter(module -> module.id().value().equals(run.provider()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no module is registered as " + run.provider()));
  }

  private int theRequestsTheDeclarationsCall() {
    int requests = 0;
    for (ADeepRun run : THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON) {
      SimulatorProvider module = theModuleOf(run);
      for (DeclaredOrigination way : module.originationFields().waysToStartAPayment()) {
        requests += 2 * way.fields().size() + 4;
      }
      for (DeclaredRead read : module.reads().reads()) {
        requests += 2 * read.fields().size() + 4;
      }
    }
    return requests;
  }

  @Test
  void
      no_hand_listed_core_route_answers_a_server_error_for_a_nul_or_an_account_id_no_row_can_carry() {
    int theRequestsTheDeclarationsCallFor = theRequestsTheDeclarationsCall();
    MultiValueMap<String, Object> hold = new LinkedMultiValueMap<>();
    hold.add("pageCode", "p-nul");
    hold.add("userId", "u-nul");
    hold.add("chargeType", "2");
    hold.add("sum", "120.50");
    hold.add("description", "A hold");
    hold.add("successUrl", "https://merchant.example/thanks");
    hold.add("cancelUrl", "https://merchant.example/cancel");
    hold.add("pageField[fullName]", "Israel Israeli");
    hold.add("pageField[phone]", "0505503144");
    String created =
        http.post()
            .uri("/api/light/server/1.0/createPaymentProcess")
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(hold)
            .retrieve()
            .body(String.class);
    JsonNode answered = json.readTree(created);
    JsonNode processId = answered.findValue("processId");
    assertThat(processId).as("the process the sweep acts on, in %s", created).isNotNull();
    String process = processId.asString();
    String bundle =
        setUp("the run bundle", raw("GET", CONTROL + "/run-bundle?testRunId=" + RUN)).getBody();
    JsonNode exported = json.readTree(bundle);
    assertThat(exported.path("testRunId").asString()).as("the run bundle's run").isEqualTo(RUN);
    assertThat(exported.path("accounts").path(0).path("accountId").asString())
        .as("the account the run bundle carries")
        .isEqualTo(ACCOUNT);
    probe(
        "POST /run-bundle/import account id",
        () ->
            json(
                "POST",
                CONTROL + "/run-bundle/import",
                "{\"testRunId\":\"nul-sweep-2\",\"bundle\":"
                    + bundle.replace("merchant-nul", NUL_IN_JSON)
                    + ",\"secrets\":{\""
                    + NUL_IN_JSON
                    + "\":{\"userId\":\"u2\",\"pageCode\":\"p2\"}}}"));
    probe(
        "POST /run-bundle/import account value",
        () ->
            json(
                "POST",
                CONTROL + "/run-bundle/import",
                "{\"testRunId\":\"nul-sweep-2\",\"bundle\":"
                    + bundle.replace("p-nul", NUL_IN_JSON)
                    + ",\"secrets\":{\"merchant-nul\":{\"userId\":\"u3\",\"pageCode\":\""
                    + NUL_IN_JSON
                    + "\"}}}"));
    probe(
        "POST /run-bundle/import secrets",
        () ->
            json(
                "POST",
                CONTROL + "/run-bundle/import",
                "{\"testRunId\":\"nul-sweep-2\",\"bundle\":"
                    + bundle
                    + ",\"secrets\":{\"merchant-nul\":{\"userId\":\""
                    + NUL_IN_JSON
                    + "\",\"pageCode\":\"p\"}}}"));
    probe(
        "POST /ui/run-bundle/import document account id",
        () ->
            form(
                "/ui/run-bundle/import",
                SELECTED
                    + "&into=nul-sweep-3&document="
                    + urlOf(bundle.replace("merchant-nul", NUL_IN_JSON))));
    String repro =
        setUp(
                "the repro bundle",
                raw("GET", CONTROL + "/repro-bundle?testRunId=" + RUN + "&key=" + process))
            .getBody();
    JsonNode reproduced = json.readTree(repro);
    assertThat(reproduced.path("testRunId").asString()).as("the repro bundle's run").isEqualTo(RUN);
    assertThat(reproduced.path("setup").path("accounts").path(0).path("accountId").asString())
        .as("the account the repro bundle carries")
        .isEqualTo(ACCOUNT);
    probe(
        "POST /repro-bundle/import account id",
        () ->
            json(
                "POST",
                CONTROL + "/repro-bundle/import",
                "{\"testRunId\":\"nul-sweep-4\",\"bundle\":"
                    + String.valueOf(repro).replace("merchant-nul", NUL_IN_JSON)
                    + "}"));
    probe(
        "POST /repro-bundle/import remap",
        () ->
            json(
                "POST",
                CONTROL + "/repro-bundle/import",
                "{\"testRunId\":\"nul-sweep-4\",\"bundle\":"
                    + repro
                    + ",\"remapProviderIds\":{\""
                    + NUL_IN_JSON
                    + "\":\""
                    + NUL_IN_JSON
                    + "\"}}"));
    probe(
        "POST /ui/repro-bundle/import document account id",
        () ->
            form(
                "/ui/repro-bundle/import",
                SELECTED
                    + "&into=nul-sweep-5&document="
                    + urlOf(String.valueOf(repro).replace("merchant-nul", NUL_IN_JSON))));

    String wide = "a".repeat(129);
    deeper(process);
    setUp(
        "stripe configuration of the persona run",
        json(
            "PUT",
            "/__simulator/stripe/config",
            "{\"testRunId\":\"nul-sweep-s\",\"accounts\":[{\"accountId\":\"merchant-1\",\"configuration\":{\"secretKey\":\"sk_test_51Personasnulprobes\",\"captureWindow\":\"P3D\"}}]}"));
    probe(
        "POST stripe /personas merchantId",
        () ->
            json(
                "POST",
                "/__simulator/stripe/personas",
                "{\"testRunId\":\"nul-sweep-s\",\"persona\":\"stripe-customer-with-visa-success\",\"merchantId\":\""
                    + NUL_IN_JSON
                    + "\"}"));
    probe(
        "POST stripe /personas merchantId 129",
        () ->
            json(
                "POST",
                "/__simulator/stripe/personas",
                "{\"testRunId\":\"nul-sweep-s\",\"persona\":\"stripe-customer-with-visa-success\",\"merchantId\":\""
                    + wide
                    + "\"}"));
    probe(
        "POST stripe /personas/preview merchantId",
        () ->
            json(
                "POST",
                "/__simulator/stripe/personas/preview",
                "{\"testRunId\":\"nul-sweep-s\",\"persona\":\"stripe-customer-with-visa-success\",\"merchantId\":\""
                    + NUL_IN_JSON
                    + "\"}"));
    probe(
        "POST stripe /ui/personas/seed merchantId",
        () ->
            form(
                "/ui/personas/seed",
                "provider=stripe&testRunId=nul-sweep-s&persona=stripe-customer-with-visa-success&confirm=yes&merchantId=a"
                    + NUL_IN_A_URL));
    probe(
        "POST stripe /ui/personas/seed merchantId 129",
        () ->
            form(
                "/ui/personas/seed",
                "provider=stripe&testRunId=nul-sweep-s&persona=stripe-customer-with-visa-success&confirm=yes&merchantId="
                    + wide));
    probe(
        "GET /reads/answer accountId 129",
        () -> raw("GET", CONTROL + "/reads/answer?testRunId=" + RUN + "&accountId=" + wide));
    probe(
        "POST /originations accountId 129",
        () -> raw("POST", CONTROL + "/originations?testRunId=" + RUN + "&accountId=" + wide));
    probe(
        "GET /ui/reads/ask accountId 129",
        () -> raw("GET", "/ui/reads/ask?" + SELECTED + "&readNamed=x&accountId=" + wide));
    probe(
        "POST /ui/objects/start accountId 129",
        () -> form("/ui/objects/start", SELECTED + "&startedAs=x&accountId=" + wide));
    probe(
        "GET /audit accountId 129",
        () -> raw("GET", CONTROL + "/audit?testRunId=" + RUN + "&accountId=" + wide));
    probe(
        "PUT /config webhooks[0].accountId 129",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"accounts\":[{\"accountId\":\"merchant-nul\",\"configuration\":{\"userId\":\"u\",\"pageCode\":\"p\"}}],\"webhooks\":[{\"accountId\":\""
                    + wide
                    + "\",\"url\":\"http://localhost:1/x\"}]}"));
    probe(
        "POST /ui/configuration/account callbackUrl 129 account",
        () ->
            form(
                "/ui/configuration/account",
                SELECTED
                    + "&accountId="
                    + wide
                    + "&callbackUrl=http://localhost:1/x&field.userId=u&field.pageCode=p"));
    probe(
        "POST /webhooks merchantId 129",
        () ->
            json(
                "POST",
                CONTROL + "/webhooks",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"merchantId\":\""
                    + wide
                    + "\",\"providerObjectId\":\""
                    + process
                    + "\"}"));
    probe(
        "POST /personas merchantId 129",
        () ->
            json(
                "POST",
                CONTROL + "/personas",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"persona\":\"x\",\"merchantId\":\""
                    + wide
                    + "\"}"));
    probe(
        "POST /fixtures/payment-methods merchantId 129",
        () ->
            json(
                "POST",
                CONTROL + "/fixtures/payment-methods",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"merchantId\":\""
                    + wide
                    + "\",\"ownerId\":\"o\",\"type\":\"card\",\"alias\":\"al\",\"card\":{\"brand\":\"VISA\",\"last4\":\"4242\",\"expMonth\":12,\"expYear\":2030,\"funding\":\"credit\"}}"));
    String account =
        "{\"accountId\":\"merchant-nul\",\"configuration\":{\"userId\":\"u\",\"pageCode\":\"p\"}}";
    String run = "\"testRunId\":\"" + RUN + "\"";
    probe(
        "PUT /config accounts[0].accountId",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":[{\"accountId\":\""
                    + NUL_IN_JSON
                    + "\",\"configuration\":{\"userId\":\"u\",\"pageCode\":\"p\"}}]}"));
    probe(
        "PUT /config accounts[0].accountId 129 code points",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":[{\"accountId\":\""
                    + "a".repeat(129)
                    + "\",\"configuration\":{\"userId\":\"u\",\"pageCode\":\"p\"}}]}"));
    probe(
        "PUT /config accounts[0].accountId 129 emoji",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":[{\"accountId\":\""
                    + "\\ud83d\\ude00".repeat(129)
                    + "\",\"configuration\":{\"userId\":\"u\",\"pageCode\":\"p\"}}]}"));
    probe(
        "PUT /config accounts[0].configuration.userId",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":[{\"accountId\":\"m\",\"configuration\":{\"userId\":\""
                    + NUL_IN_JSON
                    + "\",\"pageCode\":\"p\"}}]}"));
    probe(
        "PUT /config accounts[0].configuration key",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":[{\"accountId\":\"m\",\"configuration\":{\"userId\":\"u\",\"pageCode\":\"p\",\""
                    + NUL_IN_JSON
                    + "\":\"x\"}}]}"));
    probe(
        "PUT /config webhooks[0].accountId",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":["
                    + account
                    + "],\"webhooks\":[{\"accountId\":\""
                    + NUL_IN_JSON
                    + "\",\"url\":\"http://localhost:1/x\"}]}"));
    probe(
        "PUT /config webhooks[0].url",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"accounts\":["
                    + account
                    + "],\"webhooks\":[{\"accountId\":\"merchant-nul\",\"url\":\"http://localhost:1/"
                    + NUL_IN_JSON
                    + "\"}]}"));
    probe(
        "PUT /config routeAliases[0].from",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"routeAliases\":[{\"from\":\"http://localhost:1/"
                    + NUL_IN_JSON
                    + "\",\"to\":\"/x\"}]}"));
    probe(
        "PUT /config routeAliases[0].to",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{"
                    + run
                    + ",\"routeAliases\":[{\"from\":\"http://localhost:1/x\",\"to\":\"/"
                    + NUL_IN_JSON
                    + "\"}]}"));
    probe(
        "PUT /config settings key",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{" + run + ",\"settings\":{\"" + NUL_IN_JSON + "\":\"x\"}}"));
    probe(
        "PUT /config settings value",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{" + run + ",\"settings\":{\"webhook.retryPlan\":\"" + NUL_IN_JSON + "\"}}"));
    probe(
        "PUT /config clock.fixedNow",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{" + run + ",\"clock\":{\"fixedNow\":\"" + NUL_IN_JSON + "\"}}"));
    probe(
        "PUT /config clock.timezone",
        () ->
            json(
                "PUT",
                CONTROL + "/config",
                "{" + run + ",\"clock\":{\"timezone\":\"" + NUL_IN_JSON + "\"}}"));
    probe(
        "PUT /config testRunId",
        () -> json("PUT", CONTROL + "/config", "{\"testRunId\":\"" + NUL_IN_JSON + "\"}"));

    probe(
        "DELETE /config/accounts/{accountId} 129",
        () -> raw("DELETE", CONTROL + "/config/accounts/" + "a".repeat(129) + "?testRunId=" + RUN));
    probe(
        "DELETE /config/route-aliases from",
        () ->
            raw(
                "DELETE",
                CONTROL + "/config/route-aliases?testRunId=" + RUN + "&from=a" + NUL_IN_A_URL));
    probe(
        "POST /reset testRunId",
        () -> json("POST", CONTROL + "/reset", "{\"testRunId\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /reset scope",
        () -> json("POST", CONTROL + "/reset", "{" + run + ",\"scope\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /clock/advance advanceBy",
        () ->
            json(
                "POST",
                CONTROL + "/clock/advance",
                "{" + run + ",\"advanceBy\":\"" + NUL_IN_JSON + "\"}"));
    for (String f : List.of("merchantId", "ownerId", "type", "alias", "defaultScenario")) {
      probe(
          "POST /fixtures/payment-methods " + f,
          () -> json("POST", CONTROL + "/fixtures/payment-methods", fixture(f)));
    }
    for (String f : List.of("brand", "last4", "funding")) {
      probe(
          "POST /fixtures/payment-methods card." + f,
          () ->
              json(
                  "POST",
                  CONTROL + "/fixtures/payment-methods",
                  "{"
                      + run
                      + ",\"merchantId\":\"merchant-nul\",\"ownerId\":\"o\",\"type\":\"card\",\"alias\":\"al\",\"card\":{\"brand\":\"VISA\",\"last4\":\"4242\",\"expMonth\":12,\"expYear\":2030,\"funding\":\"credit\",\""
                      + f
                      + "\":\""
                      + NUL_IN_JSON
                      + "\"}}"));
    }
    probe(
        "POST /fixtures/payment-methods providerIds value",
        () ->
            json(
                "POST",
                CONTROL + "/fixtures/payment-methods",
                "{"
                    + run
                    + ",\"merchantId\":\"merchant-nul\",\"ownerId\":\"o\",\"type\":\"card\",\"alias\":\"al\",\"card\":{\"brand\":\"VISA\",\"last4\":\"4242\",\"expMonth\":12,\"expYear\":2030,\"funding\":\"credit\"},\"providerIds\":{\"token\":\""
                    + NUL_IN_JSON
                    + "\"}}"));
    probe(
        "POST /fixtures/payment-methods providerIds key",
        () ->
            json(
                "POST",
                CONTROL + "/fixtures/payment-methods",
                "{"
                    + run
                    + ",\"merchantId\":\"merchant-nul\",\"ownerId\":\"o\",\"type\":\"card\",\"alias\":\"al\",\"card\":{\"brand\":\"VISA\",\"last4\":\"4242\",\"expMonth\":12,\"expYear\":2030,\"funding\":\"credit\"},\"providerIds\":{\""
                    + NUL_IN_JSON
                    + "\":\"x\"}}"));
    probe(
        "GET /fixtures/payment-methods testRunId",
        () -> raw("GET", CONTROL + "/fixtures/payment-methods?testRunId=a" + NUL_IN_A_URL));

    for (String f :
        List.of(
            "merchantId",
            "providerObjectId",
            "eventType",
            "operation",
            "reuseEventId",
            "webhookJobId")) {
      probe(
          "POST /webhooks " + f,
          () ->
              json(
                  "POST",
                  CONTROL + "/webhooks",
                  "{"
                      + run
                      + ",\"merchantId\":\"merchant-nul\",\"providerObjectId\":\""
                      + process
                      + "\",\"eventType\":\"payment_process.completed\",\""
                      + f
                      + "\":\""
                      + NUL_IN_JSON
                      + "\"}"));
    }
    probe(
        "POST /webhooks/deliver-due testRunId",
        () ->
            json(
                "POST",
                CONTROL + "/webhooks/deliver-due",
                "{\"testRunId\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "GET /webhooks testRunId",
        () -> raw("GET", CONTROL + "/webhooks?testRunId=a" + NUL_IN_A_URL));
    for (String f : List.of("story", "keyedOn", "whenState", "thenState")) {
      probe(
          "POST /scenarios " + f,
          () ->
              json(
                  "POST",
                  CONTROL + "/scenarios",
                  "{"
                      + run
                      + ",\"story\":\"s\",\"whenState\":\"Started\",\"thenState\":\"Done\",\""
                      + f
                      + "\":\""
                      + NUL_IN_JSON
                      + "\",\"match\":{\"operation\":\"settleSuspendedTransaction\"},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}"));
    }
    for (String f :
        List.of(
            "merchantId",
            "orderId",
            "providerObjectId",
            "customerId",
            "paymentMethodId",
            "amount",
            "currency",
            "operation",
            "eventType")) {
      probe(
          "POST /scenarios match." + f,
          () ->
              json(
                  "POST",
                  CONTROL + "/scenarios",
                  "{"
                      + run
                      + ",\"match\":{\"operation\":\"settleSuspendedTransaction\",\""
                      + f
                      + "\":\""
                      + NUL_IN_JSON
                      + "\"},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}"));
    }
    probe(
        "POST /scenarios match.header value",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios",
                "{"
                    + run
                    + ",\"match\":{\"operation\":\"settleSuspendedTransaction\",\"header\":{\"X-A\":\""
                    + NUL_IN_JSON
                    + "\"}},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}"));
    probe(
        "POST /scenarios match.header name",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios",
                "{"
                    + run
                    + ",\"match\":{\"operation\":\"settleSuspendedTransaction\",\"header\":{\""
                    + NUL_IN_JSON
                    + "\":\"v\"}},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}"));
    for (String f : List.of("type", "providerCode", "fault", "terminalStatus")) {
      probe(
          "POST /scenarios action." + f,
          () ->
              json(
                  "POST",
                  CONTROL + "/scenarios",
                  "{"
                      + run
                      + ",\"match\":{\"operation\":\"settleSuspendedTransaction\"},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\",\""
                      + f
                      + "\":\""
                      + NUL_IN_JSON
                      + "\"}}"));
    }
    probe(
        "POST /scenarios/presets preset",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/presets",
                "{" + run + ",\"preset\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /scenarios/presets match.merchantId",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/presets",
                "{"
                    + run
                    + ",\"preset\":\"card-add-success\",\"match\":{\"merchantId\":\""
                    + NUL_IN_JSON
                    + "\"}}"));
    probe(
        "POST /scenarios/presets/preview preset",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/presets/preview",
                "{" + run + ",\"preset\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /scenarios/presets/preview match.merchantId",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/presets/preview",
                "{"
                    + run
                    + ",\"preset\":\"card-add-success\",\"match\":{\"merchantId\":\""
                    + NUL_IN_JSON
                    + "\"}}"));
    probe(
        "POST /personas/preview persona",
        () ->
            json(
                "POST",
                CONTROL + "/personas/preview",
                "{" + run + ",\"persona\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /personas persona",
        () ->
            json(
                "POST",
                CONTROL + "/personas",
                "{" + run + ",\"persona\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /personas merchantId",
        () ->
            json(
                "POST",
                CONTROL + "/personas",
                "{" + run + ",\"persona\":\"x\",\"merchantId\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /scenarios/import preset",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/import",
                "{"
                    + run
                    + ",\"provider\":\"grow\",\"preset\":\""
                    + NUL_IN_JSON
                    + "\",\"rules\":[]}"));
    probe(
        "POST /scenarios/import rules[0].match.merchantId",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/import",
                "{"
                    + run
                    + ",\"provider\":\"grow\",\"rules\":[{\"match\":{\"operation\":\"settleSuspendedTransaction\",\"merchantId\":\""
                    + NUL_IN_JSON
                    + "\"},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}]}"));
    probe(
        "POST /scenarios/import rules[0].story",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/import",
                "{"
                    + run
                    + ",\"provider\":\"grow\",\"rules\":[{\"story\":\""
                    + NUL_IN_JSON
                    + "\",\"whenState\":\"Started\",\"thenState\":\"D\",\"match\":{\"operation\":\"settleSuspendedTransaction\"},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}]}"));
    probe(
        "POST /scenarios/import provider",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/import",
                "{" + run + ",\"provider\":\"" + NUL_IN_JSON + "\",\"rules\":[]}"));
    probe(
        "GET /scenarios testRunId",
        () -> raw("GET", CONTROL + "/scenarios?testRunId=a" + NUL_IN_A_URL));

    probe(
        "GET /scenarios/{scenarioId} query-safe",
        () -> raw("GET", CONTROL + "/scenarios/scn_x?testRunId=" + RUN));

    probe(
        "GET /scenarios/{scenarioId}/diff against",
        () ->
            raw(
                "GET",
                CONTROL + "/scenarios/scn_x/diff?testRunId=" + RUN + "&against=a" + NUL_IN_A_URL));
    probe(
        "GET /scenarios/{scenarioId}/diff againstProvider",
        () ->
            raw(
                "GET",
                CONTROL
                    + "/scenarios/scn_x/diff?testRunId="
                    + RUN
                    + "&against=scn_y&againstProvider=a"
                    + NUL_IN_A_URL));
    probe(
        "GET /scenarios/{scenarioId}/diff againstTestRunId",
        () ->
            raw(
                "GET",
                CONTROL
                    + "/scenarios/scn_x/diff?testRunId="
                    + RUN
                    + "&against=scn_y&againstTestRunId=a"
                    + NUL_IN_A_URL));

    probe(
        "POST /scenarios/{scenarioId}/copy clear",
        () ->
            json(
                "POST",
                CONTROL + "/scenarios/scn_x/copy?testRunId=" + RUN,
                "{\"clear\":[\"" + NUL_IN_JSON + "\"]}"));

    probe(
        "GET /address testRunId",
        () -> raw("GET", CONTROL + "/address?testRunId=a" + NUL_IN_A_URL));
    probe(
        "GET /operations testRunId",
        () -> raw("GET", CONTROL + "/operations?testRunId=a" + NUL_IN_A_URL));
    probe(
        "GET /reads accountId",
        () -> raw("GET", CONTROL + "/reads?testRunId=" + RUN + "&accountId=a" + NUL_IN_A_URL));
    probe(
        "GET /reads readNamed",
        () ->
            raw(
                "GET",
                CONTROL
                    + "/reads?testRunId="
                    + RUN
                    + "&accountId=merchant-nul&readNamed=a"
                    + NUL_IN_A_URL));
    probe(
        "GET /reads/answer accountId",
        () ->
            raw("GET", CONTROL + "/reads/answer?testRunId=" + RUN + "&accountId=a" + NUL_IN_A_URL));
    probe(
        "GET /reads/answer readNamed",
        () ->
            raw(
                "GET",
                CONTROL
                    + "/reads/answer?testRunId="
                    + RUN
                    + "&accountId=merchant-nul&readNamed=a"
                    + NUL_IN_A_URL));
    probe(
        "GET /reads/answer field",
        () ->
            raw(
                "GET",
                CONTROL
                    + "/reads/answer?testRunId="
                    + RUN
                    + "&accountId=merchant-nul&readNamed=x&field=k:a"
                    + NUL_IN_A_URL));
    probe(
        "GET /originations accountId",
        () ->
            raw("GET", CONTROL + "/originations?testRunId=" + RUN + "&accountId=a" + NUL_IN_A_URL));
    probe(
        "GET /originations startedAs",
        () ->
            raw(
                "GET",
                CONTROL
                    + "/originations?testRunId="
                    + RUN
                    + "&accountId=merchant-nul&startedAs=a"
                    + NUL_IN_A_URL));
    probe(
        "POST /originations accountId",
        () ->
            raw(
                "POST",
                CONTROL + "/originations?testRunId=" + RUN + "&accountId=a" + NUL_IN_A_URL));
    probe(
        "POST /originations startedAs",
        () ->
            raw(
                "POST",
                CONTROL
                    + "/originations?testRunId="
                    + RUN
                    + "&accountId=merchant-nul&startedAs=a"
                    + NUL_IN_A_URL));
    probe(
        "POST /originations field",
        () ->
            raw(
                "POST",
                CONTROL
                    + "/originations?testRunId="
                    + RUN
                    + "&accountId=merchant-nul&startedAs=x&field=k:a"
                    + NUL_IN_A_URL));
    probe(
        "GET /run-bundle testRunId",
        () -> raw("GET", CONTROL + "/run-bundle?testRunId=a" + NUL_IN_A_URL));
    probe(
        "GET /repro-bundle key",
        () -> raw("GET", CONTROL + "/repro-bundle?testRunId=" + RUN + "&key=a" + NUL_IN_A_URL));

    probe(
        "GET /accounts/{accountId}/balance 129",
        () -> raw("GET", CONTROL + "/accounts/" + "a".repeat(129) + "/balance?testRunId=" + RUN));

    probe(
        "POST /hosted/{providerObjectId}/complete outcome",
        () ->
            json(
                "POST",
                CONTROL + "/hosted/" + process + "/complete",
                "{" + run + ",\"outcome\":\"" + NUL_IN_JSON + "\"}"));
    probe(
        "POST /hosted/{providerObjectId}/complete card",
        () ->
            json(
                "POST",
                CONTROL + "/hosted/" + process + "/complete",
                "{" + run + ",\"outcome\":\"PAID\",\"card\":\"" + NUL_IN_JSON + "\"}"));

    probe(
        "GET /idempotency after",
        () -> raw("GET", CONTROL + "/idempotency?testRunId=" + RUN + "&after=a" + NUL_IN_A_URL));
    probe(
        "GET /idempotency limit",
        () -> raw("GET", CONTROL + "/idempotency?testRunId=" + RUN + "&limit=a" + NUL_IN_A_URL));
    probe(
        "GET /objects after",
        () -> raw("GET", CONTROL + "/objects?testRunId=" + RUN + "&after=a" + NUL_IN_A_URL));
    probe(
        "GET /objects limit",
        () -> raw("GET", CONTROL + "/objects?testRunId=" + RUN + "&limit=a" + NUL_IN_A_URL));
    for (String f :
        List.of(
            "auditId",
            "accountId",
            "origin",
            "direction",
            "method",
            "status",
            "providerObjectId",
            "scenarioId",
            "from",
            "until",
            "after",
            "limit")) {
      probe(
          "GET /audit " + f,
          () -> raw("GET", CONTROL + "/audit?testRunId=" + RUN + "&" + f + "=a" + NUL_IN_A_URL));
    }

    probe("GET /ui provider", () -> raw("GET", "/ui?provider=a" + NUL_IN_A_URL));
    probe("GET /ui testRunId", () -> raw("GET", "/ui?provider=grow&testRunId=a" + NUL_IN_A_URL));
    for (String f :
        List.of(
            "auditId",
            "accountId",
            "origin",
            "direction",
            "method",
            "status",
            "providerObjectId",
            "scenarioId",
            "from",
            "until",
            "after",
            "limit",
            "open",
            "values")) {
      probe(
          "GET /ui/audit " + f,
          () -> raw("GET", "/ui/audit?" + SELECTED + "&" + f + "=a" + NUL_IN_A_URL));
    }
    probe(
        "GET /ui/configuration open",
        () -> raw("GET", "/ui/configuration?" + SELECTED + "&open=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/configuration values",
        () -> raw("GET", "/ui/configuration?" + SELECTED + "&values=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/configuration/clock fixedNow",
        () -> form("/ui/configuration/clock", SELECTED + "&fixedNow=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/configuration/clock/advance advanceBy",
        () -> form("/ui/configuration/clock/advance", SELECTED + "&advanceBy=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/configuration/route-alias from",
        () ->
            form(
                "/ui/configuration/route-alias",
                SELECTED + "&from=http://localhost:1/a" + NUL_IN_A_URL + "&to=/x"));
    probe(
        "POST /ui/configuration/route-alias to",
        () ->
            form(
                "/ui/configuration/route-alias",
                SELECTED + "&from=http://localhost:1/a&to=/a" + NUL_IN_A_URL));
    probe(
        "POST /ui/configuration/route-alias/release from",
        () ->
            form(
                "/ui/configuration/route-alias/release",
                SELECTED + "&from=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "POST /ui/configuration/settings value",
        () ->
            form(
                "/ui/configuration/settings",
                SELECTED + "&setting.webhook.retryPlan=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/configuration/settings key",
        () -> form("/ui/configuration/settings", SELECTED + "&setting.a" + NUL_IN_A_URL + "=x"));
    probe(
        "POST /ui/configuration/account/remove accountId",
        () ->
            form(
                "/ui/configuration/account/remove",
                SELECTED + "&accountId=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "POST /ui/configuration/account/remove accountId 129",
        () ->
            form(
                "/ui/configuration/account/remove",
                SELECTED + "&accountId=" + "a".repeat(129) + "&confirm=yes"));
    probe(
        "GET /ui/configuration/account accountId",
        () -> raw("GET", "/ui/configuration/account?" + SELECTED + "&accountId=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/configuration/account callbackUrl",
        () ->
            raw("GET", "/ui/configuration/account?" + SELECTED + "&callbackUrl=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/configuration/account accountId",
        () ->
            form(
                "/ui/configuration/account",
                SELECTED + "&accountId=a" + NUL_IN_A_URL + "&field.userId=u&field.pageCode=p"));
    probe(
        "POST /ui/configuration/account accountId 129",
        () ->
            form(
                "/ui/configuration/account",
                SELECTED + "&accountId=" + "a".repeat(129) + "&field.userId=u&field.pageCode=p"));
    probe(
        "POST /ui/configuration/account callbackUrl",
        () ->
            form(
                "/ui/configuration/account",
                SELECTED
                    + "&accountId=m&callbackUrl=http://localhost:1/a"
                    + NUL_IN_A_URL
                    + "&field.userId=u&field.pageCode=p"));
    probe(
        "POST /ui/configuration/account value",
        () ->
            form(
                "/ui/configuration/account",
                SELECTED + "&accountId=m&field.userId=a" + NUL_IN_A_URL + "&field.pageCode=p"));

    probe(
        "GET /ui/dashboard runMatch",
        () -> raw("GET", "/ui/dashboard?" + SELECTED + "&runMatch=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/dashboard/test-run newTestRunId",
        () -> form("/ui/dashboard/test-run", SELECTED + "&newTestRunId=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/dashboard/reset runMatch",
        () -> form("/ui/dashboard/reset", SELECTED + "&runMatch=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/dashboard/forget forgetTestRunId",
        () ->
            form(
                "/ui/dashboard/forget",
                SELECTED + "&forgetTestRunId=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "POST /ui/dashboard/forget runMatch",
        () ->
            form(
                "/ui/dashboard/forget",
                SELECTED + "&forgetTestRunId=other&confirm=yes&runMatch=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/correlation open",
        () -> raw("GET", "/ui/correlation?" + SELECTED + "&open=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/correlation values",
        () -> raw("GET", "/ui/correlation?" + SELECTED + "&values=a" + NUL_IN_A_URL));
    for (String f :
        List.of(
            "open",
            "values",
            "providerObjectId",
            "eventType",
            "delayMs",
            "reuseEventId",
            "refusal")) {
      probe(
          "GET /ui/webhooks " + f,
          () -> raw("GET", "/ui/webhooks?" + SELECTED + "&" + f + "=a" + NUL_IN_A_URL));
    }
    for (String f : List.of("providerObjectId", "eventType", "delayMs", "reuseEventId")) {
      probe(
          "POST /ui/webhooks/send " + f,
          () ->
              form(
                  "/ui/webhooks/send",
                  SELECTED
                      + "&providerObjectId="
                      + process
                      + "&eventType=payment_process.completed&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    probe(
        "POST /ui/webhooks/retry deliveryId",
        () -> form("/ui/webhooks/retry", SELECTED + "&deliveryId=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/webhooks/retry targetUrl",
        () ->
            form(
                "/ui/webhooks/retry",
                SELECTED + "&deliveryId=whd_x&targetUrl=http://localhost:1/a" + NUL_IN_A_URL));
    probe(
        "POST /ui/webhooks/deliver-due testRunId",
        () -> form("/ui/webhooks/deliver-due", "provider=grow&testRunId=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/idempotency after",
        () -> raw("GET", "/ui/idempotency?" + SELECTED + "&after=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/idempotency limit",
        () -> raw("GET", "/ui/idempotency?" + SELECTED + "&limit=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/objects providerObjectId",
        () -> raw("GET", "/ui/objects?" + SELECTED + "&providerObjectId=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/objects after",
        () -> raw("GET", "/ui/objects?" + SELECTED + "&after=a" + NUL_IN_A_URL));
    probe(
        "GET /ui/objects limit",
        () -> raw("GET", "/ui/objects?" + SELECTED + "&limit=a" + NUL_IN_A_URL));
    for (String f : List.of("providerObjectId", "action", "amount", "returnTo")) {
      probe(
          "POST /ui/objects/act " + f,
          () ->
              form(
                  "/ui/objects/act",
                  SELECTED
                      + "&providerObjectId="
                      + process
                      + "&action=refund&confirm=yes&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    for (String f : List.of("providerObjectId", "outcome", "card", "returnTo")) {
      probe(
          "POST /ui/objects/complete " + f,
          () ->
              form(
                  "/ui/objects/complete",
                  SELECTED
                      + "&providerObjectId="
                      + process
                      + "&outcome=PAID&confirm=yes&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    for (String f : List.of("providerObjectId", "eventType", "returnTo")) {
      probe(
          "POST /ui/objects/webhook " + f,
          () ->
              form(
                  "/ui/objects/webhook",
                  SELECTED
                      + "&providerObjectId="
                      + process
                      + "&eventType=payment_process.completed&confirm=yes&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    for (String f : List.of("providerObjectId", "followUp", "returnTo")) {
      probe(
          "POST /ui/objects/follow-up " + f,
          () ->
              form(
                  "/ui/objects/follow-up",
                  SELECTED
                      + "&providerObjectId="
                      + process
                      + "&followUp=x&confirm=yes&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    for (String f : List.of("accountId", "startedAs", "started")) {
      probe(
          "GET /ui/objects/new " + f,
          () ->
              raw(
                  "GET",
                  "/ui/objects/new?"
                      + SELECTED
                      + "&accountId=merchant-nul&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    for (String f : List.of("accountId", "startedAs", "returnTo", "value.amount", "amount")) {
      probe(
          "POST /ui/objects/start " + f,
          () ->
              form(
                  "/ui/objects/start",
                  SELECTED + "&accountId=merchant-nul&startedAs=x&" + f + "=a" + NUL_IN_A_URL));
    }
    probe(
        "GET /ui/pairing testRunId",
        () -> raw("GET", "/ui/pairing?provider=grow&testRunId=a" + NUL_IN_A_URL));
    for (String f :
        List.of(
            "merchantId",
            "ownerId",
            "type",
            "alias",
            "defaultScenario",
            "brand",
            "last4",
            "providerId.token")) {
      probe(
          "POST /ui/payment-methods/seed " + f,
          () ->
              form(
                  "/ui/payment-methods/seed",
                  SELECTED
                      + "&merchantId=merchant-nul&ownerId=o&type=card&alias=al&brand=VISA&last4=4242&expMonth=12&expYear=2030&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    probe(
        "POST /ui/payment-methods/remove fixtureId",
        () ->
            form(
                "/ui/payment-methods/remove",
                SELECTED + "&fixtureId=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "POST /ui/personas/seed persona",
        () -> form("/ui/personas/seed", SELECTED + "&persona=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "POST /ui/personas/seed merchantId",
        () ->
            form(
                "/ui/personas/seed",
                SELECTED + "&persona=x&merchantId=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "GET /ui/repro-bundle key",
        () -> raw("GET", "/ui/repro-bundle?" + SELECTED + "&key=a" + NUL_IN_A_URL));
    for (String f : List.of("key", "into", "document", "secrets", "remap")) {
      probe(
          "POST /ui/repro-bundle/import " + f,
          () -> form("/ui/repro-bundle/import", SELECTED + "&" + f + "=a" + NUL_IN_A_URL));
    }
    for (String f : List.of("accountId", "readNamed", "value.x")) {
      probe(
          "GET /ui/reads " + f,
          () ->
              raw(
                  "GET",
                  "/ui/reads?" + SELECTED + "&accountId=merchant-nul&" + f + "=a" + NUL_IN_A_URL));
      probe(
          "GET /ui/reads/ask " + f,
          () ->
              raw(
                  "GET",
                  "/ui/reads/ask?"
                      + SELECTED
                      + "&accountId=merchant-nul&readNamed=x&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    for (String f : List.of("open", "values", "refusal")) {
      probe(
          "GET /ui/scenarios " + f,
          () -> raw("GET", "/ui/scenarios?" + SELECTED + "&" + f + "=a" + NUL_IN_A_URL));
    }
    for (String f :
        List.of(
            "operation",
            "merchantId",
            "orderId",
            "providerObjectId",
            "customerId",
            "paymentMethodId",
            "amount",
            "currency",
            "eventType",
            "headerName",
            "headerValue",
            "story",
            "keyedOn",
            "whenState",
            "thenState",
            "actionType",
            "providerCode",
            "fault")) {
      probe(
          "POST /ui/scenarios/write " + f,
          () ->
              form(
                  "/ui/scenarios/write",
                  SELECTED
                      + "&operation=settleSuspendedTransaction&actionType=TERMINAL_FAILURE&providerCode=813&headerName=X-A&headerValue=v&story=s&whenState=Started&thenState=D&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    probe(
        "POST /ui/scenarios/preset preset",
        () -> form("/ui/scenarios/preset", SELECTED + "&preset=a" + NUL_IN_A_URL + "&confirm=yes"));
    probe(
        "POST /ui/scenarios/import document",
        () -> form("/ui/scenarios/import", SELECTED + "&document=a" + NUL_IN_A_URL));
    probe(
        "POST /ui/scenarios/import document json",
        () ->
            form(
                "/ui/scenarios/import",
                SELECTED
                    + "&document="
                    + urlOf(
                        "{\"provider\":\"grow\",\"rules\":[{\"match\":{\"operation\":\"settleSuspendedTransaction\",\"merchantId\":\""
                            + NUL_IN_JSON
                            + "\"},\"action\":{\"type\":\"TERMINAL_FAILURE\",\"providerCode\":\"813\"}}]}")));
    probe(
        "POST /ui/scenarios/delete scenarioId",
        () ->
            form(
                "/ui/scenarios/delete",
                SELECTED + "&scenarioId=a" + NUL_IN_A_URL + "&confirm=yes"));
    for (String f : List.of("into", "document", "secrets")) {
      probe(
          "POST /ui/run-bundle/import " + f,
          () -> form("/ui/run-bundle/import", SELECTED + "&" + f + "=a" + NUL_IN_A_URL));
    }
    for (String f : List.of("left", "right", "rightProvider", "rightTestRunId", "refusal")) {
      probe(
          "GET /ui/scenarios/diff " + f,
          () ->
              raw(
                  "GET",
                  "/ui/scenarios/diff?"
                      + SELECTED
                      + "&left=scn_x&right=scn_y&"
                      + f
                      + "=a"
                      + NUL_IN_A_URL));
    }
    probe(
        "POST /ui/scenarios/diff/copy copiedFrom",
        () ->
            form(
                "/ui/scenarios/diff/copy",
                SELECTED
                    + "&copiedFrom=a"
                    + NUL_IN_A_URL
                    + "&operation=settleSuspendedTransaction&actionType=TERMINAL_FAILURE&providerCode=813"));
    probe(
        "POST /ui/scenarios/diff/copy merchantId",
        () ->
            form(
                "/ui/scenarios/diff/copy",
                SELECTED
                    + "&copiedFrom=scn_x&operation=settleSuspendedTransaction&actionType=TERMINAL_FAILURE&providerCode=813&merchantId=a"
                    + NUL_IN_A_URL));
    for (String f : List.of("key", "open", "values")) {
      probe(
          "GET /ui/timeline " + f,
          () -> raw("GET", "/ui/timeline?" + SELECTED + "&" + f + "=a" + NUL_IN_A_URL));
    }

    assertThat(notPastTheirFirstRefusal)
        .as(
            "these declared ways and reads refused the values the sweep fills in, so a NUL sent to"
                + " them never reached what they keep")
        .isEmpty();
    assertThat(sent)
        .hasSize(THE_HAND_LISTED_REQUESTS_THIS_SWEEP_SENDS + theRequestsTheDeclarationsCallFor);
    assertThat(answeredAServerError)
        .as(
            "of %d requests carrying a NUL or an account id no row can carry, these answered a"
                + " server error instead of a refusal",
            sent.size())
        .isEmpty();
    assertThat(drawnElsewhere)
        .as("these refusals were not drawn on the screen their form asked to return to")
        .isEmpty();
  }

  @Test
  void the_container_refuses_a_nul_in_a_path_segment_before_any_core_route_reads_it() {
    List<AuditRecord> before = theRowsTheTrailHolds();
    List<String> segments =
        List.of(
            "DELETE " + CONTROL + "/config/accounts/a" + NUL_IN_A_URL + "b",
            "DELETE " + CONTROL + "/fixtures/payment-methods/a" + NUL_IN_A_URL + "b",
            "GET " + CONTROL + "/scenarios/a" + NUL_IN_A_URL + "b",
            "GET " + CONTROL + "/scenarios/a" + NUL_IN_A_URL + "/diff?against=scn_x",
            "POST " + CONTROL + "/scenarios/a" + NUL_IN_A_URL + "/copy",
            "DELETE " + CONTROL + "/scenarios/a" + NUL_IN_A_URL,
            "GET " + CONTROL + "/accounts/a" + NUL_IN_A_URL + "b/balance",
            "POST " + CONTROL + "/hosted/a" + NUL_IN_A_URL + "b/complete",
            "POST " + CONTROL + "/objects/a" + NUL_IN_A_URL + "b/follow-ups/x",
            "POST " + CONTROL + "/objects/pp_1/follow-ups/a" + NUL_IN_A_URL,
            "GET " + CONTROL + "/state/a" + NUL_IN_A_URL + "b",
            "GET /__simulator/a" + NUL_IN_A_URL + "/audit",
            "GET /ui/x/a" + NUL_IN_A_URL + "/s",
            "GET /ui/x/grow/a" + NUL_IN_A_URL);

    for (String segment : segments) {
      String method = segment.substring(0, segment.indexOf(' '));
      String path = segment.substring(segment.indexOf(' ') + 1);
      String uri = path + (path.contains("?") ? "&" : "?") + "testRunId=" + RUN;
      ResponseEntity<String> refused =
          method.equals("GET") || method.equals("DELETE")
              ? raw(method, uri)
              : json(method, uri, "{\"testRunId\":\"" + RUN + "\",\"outcome\":\"PAID\"}");
      assertThat(refused.getStatusCode().value()).as(segment).isEqualTo(400);
      assertThat(String.valueOf(refused.getBody()))
          .as(segment)
          .contains("HTTP Status 400 – Bad Request");
    }
    assertThat(theRowsTheTrailHolds())
        .as("the rows a request the app read would have left")
        .isEqualTo(before);
  }

  private List<AuditRecord> theRowsTheTrailHolds() {
    List<AuditRecord> rows = new ArrayList<>();
    for (SimulatorProvider module : providers.modules()) {
      rows.addAll(trail.of(module.id(), TestRunId.of(RUN)));
      rows.addAll(trail.of(module.id(), TestRunId.UNKNOWN));
    }
    return rows;
  }

  @Test
  void every_column_an_account_is_named_in_holds_the_longest_identity_a_row_names() {
    List<Map<String, Object>> columns =
        jdbc.sql(
                "select table_name, column_name, data_type, character_maximum_length"
                    + " from information_schema.columns where table_schema = current_schema()"
                    + " and (column_name like '%account_id' or column_name like '%merchant_id')"
                    + " order by table_name, column_name")
            .query()
            .listOfRows();

    assertThat(columns).hasSizeGreaterThan(THE_ACCOUNT_COLUMNS_THE_SCHEMA_HOLDS_AT_LEAST);
    assertThat(columns)
        .filteredOn(
            column ->
                !"text".equals(column.get("data_type"))
                    && ((Number) column.get("character_maximum_length")).intValue() < 128)
        .isEmpty();
  }

  private void deeper(String process) {
    for (ADeepRun run : THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON) {
      for (Map<String, Object> way : theWaysOf(run, null)) {
        ResponseEntity<String> started = start(run, way, theValuesOf(run, way, "fields"));
        Object payerPage = way.get("thePayerPageThisSimulatorServes");
        if (payerPage != null && started.getStatusCode().value() == 201) {
          String left = json.readTree(started.getBody()).path("providerObjectId").asString();
          String completion =
              "/__simulator/" + run.provider() + "/hosted/" + urlOf(left) + "/complete";
          String paid = "{\"testRunId\":\"" + RUN + "\",\"outcome\":\"PAID\"";
          if (!json("POST", completion, paid + "}").getStatusCode().is2xxSuccessful()) {
            json("POST", completion, paid + ",\"card\":\"saved-for-the-sweep\"}");
          }
          Map<String, String> given =
              new LinkedHashMap<>(
                  theValuesTheirRunsWereGiven.getOrDefault(run.provider(), Map.of()));
          run.aFinishedPayerPageSentInPlaceOf().keySet().forEach(key -> given.put(key, left));
          theValuesTheirRunsWereGiven.put(run.provider(), given);
        }
      }
    }
    returningTo(
        process,
        String.valueOf(
            theWaysOf(THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON.getFirst(), null)
                .getFirst()
                .get("startedAs")));
    String wide = "a".repeat(129);
    for (ADeepRun run : THE_RUNS_EVERY_DECLARED_WAY_IS_PROBED_ON) {
      String control = "/__simulator/" + run.provider();
      String selected = "provider=" + run.provider() + "&testRunId=" + RUN;
      for (Map<String, Object> declared : theWaysOf(run, null)) {
        String startedAs = String.valueOf(declared.get("startedAs"));
        Map<String, Object> way = theOneNamed(theWaysOf(run, startedAs), "startedAs", startedAs);
        Map<String, String> values = theValuesOf(run, way, "fields");
        List<String> shapes = new ArrayList<>();
        shapes.add(null);
        run.aFinishedPayerPageSentInPlaceOf().keySet().stream()
            .filter(values::containsKey)
            .forEach(shapes::add);
        for (String inPlace : shapes) {
          ResponseEntity<String> baseline =
              raw(
                  "POST",
                  control
                      + "/originations?testRunId="
                      + RUN
                      + "&accountId="
                      + ACCOUNT
                      + "&startedAs="
                      + urlOf(startedAs)
                      + fieldsOf(run, values, null, inPlace, "field=", "="));
          if (baseline.getStatusCode().value() != 201) {
            notPastTheirFirstRefusal.add(
                run.provider()
                    + " "
                    + startedAs
                    + " sending "
                    + inPlace
                    + " "
                    + values
                    + " "
                    + baseline.getStatusCode().value()
                    + " "
                    + baseline.getBody());
          }
        }
        String asked = "&accountId=" + ACCOUNT + "&startedAs=" + urlOf(startedAs);
        for (String key : values.keySet()) {
          probe(
              "POST " + control + "/originations " + startedAs + " field " + key,
              () ->
                  raw(
                      "POST",
                      control
                          + "/originations?testRunId="
                          + RUN
                          + asked
                          + fieldsOf(run, values, key, "field=", "=")));
          probe(
              "POST /ui/objects/start " + run.provider() + " " + startedAs + " field " + key,
              () ->
                  form(
                      "/ui/objects/start",
                      selected + asked + fieldsOf(run, values, key, "field.", "=")));
        }
        String fromStartedAs = "&startedAs=" + urlOf(startedAs);
        probe(
            "POST " + control + "/originations " + startedAs + " accountId",
            () ->
                raw(
                    "POST",
                    control
                        + "/originations?testRunId="
                        + RUN
                        + "&accountId=a"
                        + NUL_IN_A_URL
                        + fromStartedAs
                        + fieldsOf(run, values, null, "field=", "=")));
        probe(
            "POST " + control + "/originations " + startedAs + " accountId 129",
            () ->
                raw(
                    "POST",
                    control
                        + "/originations?testRunId="
                        + RUN
                        + "&accountId="
                        + wide
                        + fromStartedAs
                        + fieldsOf(run, values, null, "field=", "=")));
        probe(
            "POST /ui/objects/start " + run.provider() + " " + startedAs + " accountId",
            () ->
                form(
                    "/ui/objects/start",
                    selected
                        + "&accountId=a"
                        + NUL_IN_A_URL
                        + fromStartedAs
                        + fieldsOf(run, values, null, "field.", "=")));
        probe(
            "POST /ui/objects/start " + run.provider() + " " + startedAs + " accountId 129",
            () ->
                form(
                    "/ui/objects/start",
                    selected
                        + "&accountId="
                        + wide
                        + fromStartedAs
                        + fieldsOf(run, values, null, "field.", "=")));
      }
      for (Map<String, Object> declared : theReadsOf(run, null)) {
        String named = String.valueOf(declared.get("readNamed"));
        Map<String, Object> read = theOneNamed(theReadsOf(run, named), "readNamed", named);
        Map<String, String> values = theValuesOf(run, read, "fields");
        String asked = "&readNamed=" + urlOf(named);
        ResponseEntity<String> baseline =
            raw(
                "GET",
                control
                    + "/reads/answer?testRunId="
                    + RUN
                    + "&accountId="
                    + ACCOUNT
                    + asked
                    + fieldsOf(run, values, null, "field=", "="));
        if (baseline.getStatusCode().value() != 200) {
          notPastTheirFirstRefusal.add(
              run.provider()
                  + " "
                  + named
                  + " "
                  + values
                  + " "
                  + baseline.getStatusCode().value()
                  + " "
                  + baseline.getBody());
        }
        for (String key : values.keySet()) {
          probe(
              "GET " + control + "/reads/answer " + named + " field " + key,
              () ->
                  raw(
                      "GET",
                      control
                          + "/reads/answer?testRunId="
                          + RUN
                          + "&accountId="
                          + ACCOUNT
                          + asked
                          + fieldsOf(run, values, key, "field=", "=")));
          probe(
              "GET /ui/reads/ask " + run.provider() + " " + named + " field " + key,
              () ->
                  raw(
                      "GET",
                      "/ui/reads/ask?"
                          + selected
                          + "&accountId="
                          + ACCOUNT
                          + asked
                          + fieldsOf(run, values, key, "field.", "=")));
        }
        probe(
            "GET " + control + "/reads/answer " + named + " accountId",
            () ->
                raw(
                    "GET",
                    control
                        + "/reads/answer?testRunId="
                        + RUN
                        + "&accountId=a"
                        + NUL_IN_A_URL
                        + asked
                        + fieldsOf(run, values, null, "field=", "=")));
        probe(
            "GET " + control + "/reads/answer " + named + " accountId 129",
            () ->
                raw(
                    "GET",
                    control
                        + "/reads/answer?testRunId="
                        + RUN
                        + "&accountId="
                        + wide
                        + asked
                        + fieldsOf(run, values, null, "field=", "=")));
        probe(
            "GET /ui/reads/ask " + run.provider() + " " + named + " accountId",
            () ->
                raw(
                    "GET",
                    "/ui/reads/ask?"
                        + selected
                        + "&accountId=a"
                        + NUL_IN_A_URL
                        + asked
                        + fieldsOf(run, values, null, "field.", "=")));
        probe(
            "GET /ui/reads/ask " + run.provider() + " " + named + " accountId 129",
            () ->
                raw(
                    "GET",
                    "/ui/reads/ask?"
                        + selected
                        + "&accountId="
                        + wide
                        + asked
                        + fieldsOf(run, values, null, "field.", "=")));
      }
    }
    probe(
        "POST /webhooks deep reuseEventId",
        () ->
            json(
                "POST",
                CONTROL + "/webhooks",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"providerObjectId\":\""
                    + process
                    + "\",\"eventType\":\"payment_process.completed\",\"reuseEventId\":\""
                    + NUL_IN_JSON
                    + "\"}"));
    probe(
        "POST /webhooks deep merchantId",
        () ->
            json(
                "POST",
                CONTROL + "/webhooks",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"providerObjectId\":\""
                    + process
                    + "\",\"eventType\":\"payment_process.completed\",\"merchantId\":\""
                    + NUL_IN_JSON
                    + "\"}"));
    probe(
        "POST /webhooks deep RETRY webhookJobId",
        () ->
            json(
                "POST",
                CONTROL + "/webhooks",
                "{\"testRunId\":\""
                    + RUN
                    + "\",\"operation\":\"RETRY\",\"webhookJobId\":\""
                    + NUL_IN_JSON
                    + "\"}"));
    probe(
        "POST /ui/webhooks/send deep reuseEventId",
        () ->
            form(
                "/ui/webhooks/send",
                SELECTED
                    + "&providerObjectId="
                    + process
                    + "&eventType=payment_process.completed&reuseEventId=a"
                    + NUL_IN_A_URL));
  }

  private ResponseEntity<String> start(
      ADeepRun run, Map<String, Object> way, Map<String, String> values) {
    return raw(
        "POST",
        "/__simulator/"
            + run.provider()
            + "/originations?testRunId="
            + RUN
            + "&accountId="
            + ACCOUNT
            + "&startedAs="
            + urlOf(String.valueOf(way.get("startedAs")))
            + fieldsOf(run, values, null, "field=", "="));
  }

  private List<Map<String, Object>> theWaysOf(ADeepRun run, @Nullable String startedAs) {
    return theDeclarations(
        run,
        "/originations",
        "waysToStartAPayment",
        startedAs == null ? "" : "&startedAs=" + urlOf(startedAs));
  }

  private List<Map<String, Object>> theReadsOf(ADeepRun run, @Nullable String readNamed) {
    return theDeclarations(
        run, "/reads", "reads", readNamed == null ? "" : "&readNamed=" + urlOf(readNamed));
  }

  private static Map<String, Object> theOneNamed(
      List<Map<String, Object>> declared, String namedBy, String name) {
    return declared.stream()
        .filter(one -> name.equals(String.valueOf(one.get(namedBy))))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no declaration named " + name + " in " + declared));
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> theDeclarations(
      ADeepRun run, String path, String listedUnder, String narrowedTo) {
    Map<String, Object> declared =
        http.get()
            .uri(
                URI.create(
                    "http://localhost:"
                        + port
                        + "/__simulator/"
                        + run.provider()
                        + path
                        + "?testRunId="
                        + RUN
                        + "&accountId="
                        + ACCOUNT
                        + narrowedTo))
            .retrieve()
            .body(new ParameterizedTypeReference<Map<String, Object>>() {});
    assertThat(declared).as("%s %s", run.provider(), path).isNotNull().containsKey(listedUnder);
    return (List<Map<String, Object>>) declared.get(listedUnder);
  }

  @SuppressWarnings("unchecked")
  private Map<String, String> theValuesOf(
      ADeepRun run, Map<String, Object> declared, String listedUnder) {
    Map<String, String> typed = new LinkedHashMap<>(run.typedValues());
    typed.putAll(theValuesTheirRunsWereGiven.getOrDefault(run.provider(), Map.of()));
    Map<String, String> values = new LinkedHashMap<>();
    assertThat(declared).as("%s %s", run.provider(), listedUnder).containsKey(listedUnder);
    for (Map<String, Object> field : (List<Map<String, Object>>) declared.get(listedUnder)) {
      assertThat(field).as("a field %s declares", run.provider()).containsKey("theValuesItOffers");
      String key = String.valueOf(field.get("key"));
      Object suggestion = field.get("theValueItSuggests");
      List<Map<String, Object>> offered =
          (List<Map<String, Object>>) field.get("theValuesItOffers");
      if (typed.containsKey(key)) {
        values.put(key, typed.get(key));
      } else if (suggestion != null) {
        values.put(key, String.valueOf(suggestion));
      } else if (!offered.isEmpty()) {
        values.put(key, String.valueOf(offered.getFirst().get("value")));
      } else {
        values.put(key, "x");
      }
    }
    return values;
  }

  private String fieldsOf(
      ADeepRun run,
      Map<String, String> values,
      @Nullable String nulIn,
      String prefix,
      String between) {
    return fieldsOf(run, values, nulIn, nulIn, prefix, between);
  }

  private String fieldsOf(
      ADeepRun run,
      Map<String, String> values,
      @Nullable String nulIn,
      @Nullable String sentInPlace,
      String prefix,
      String between) {
    int request = fresh++;
    StringBuilder sent = new StringBuilder();
    List<String> leftOut = new ArrayList<>(run.aFinishedPayerPageSentInPlaceOf().keySet());
    String inItsPlace =
        sentInPlace == null ? null : run.aFinishedPayerPageSentInPlaceOf().get(sentInPlace);
    if (inItsPlace != null) {
      leftOut.remove(sentInPlace);
      leftOut.add(inItsPlace);
    }
    values.forEach(
        (key, value) -> {
          if (leftOut.contains(key)) {
            return;
          }
          String filled = run.freshEveryRequest().contains(key) ? value + request : value;
          String v = key.equals(nulIn) ? withANulInside(filled) : filled;
          if (prefix.endsWith("=")) {
            sent.append("&").append(prefix).append(urlOf(key + between + v));
          } else {
            sent.append("&").append(prefix).append(urlOf(key)).append("=").append(urlOf(v));
          }
        });
    return sent.toString();
  }

  private void returningTo(String process, String startedAs) {
    Map<String, Map<String, String>> forms = new LinkedHashMap<>();
    forms.put(
        "/ui/objects/act",
        theFields(
            "providerObjectId", process, "action", "refund", "amount", "1", "confirm", "yes"));
    forms.put(
        "/ui/objects/complete",
        theFields("providerObjectId", process, "outcome", "PAID", "confirm", "yes"));
    forms.put(
        "/ui/objects/webhook",
        theFields(
            "providerObjectId",
            process,
            "eventType",
            "payment_process.completed",
            "confirm",
            "yes"));
    forms.put(
        "/ui/objects/follow-up",
        theFields("providerObjectId", process, "followUp", "x", "confirm", "yes"));
    forms.put("/ui/objects/start", theFields("accountId", "merchant-nul", "startedAs", startedAs));
    forms.forEach(
        (path, fields) -> {
          for (String holdingANul : fields.keySet()) {
            StringBuilder body =
                new StringBuilder(SELECTED + "&returnTo=" + urlOf(A_SCREEN_A_FORM_RETURNS_TO));
            fields.forEach(
                (name, value) ->
                    body.append('&')
                        .append(name)
                        .append('=')
                        .append(name.equals(holdingANul) ? "a" + NUL_IN_A_URL : urlOf(value)));
            probe(
                "POST " + path + " " + holdingANul + " returning to " + A_SCREEN_A_FORM_RETURNS_TO,
                () -> followed(path, body.toString()));
          }
        });
  }

  private static Map<String, String> theFields(String... namesAndValues) {
    Map<String, String> fields = new LinkedHashMap<>();
    for (int at = 0; at < namesAndValues.length; at += 2) {
      fields.put(namesAndValues[at], namesAndValues[at + 1]);
    }
    return fields;
  }

  private ResponseEntity<String> followed(String path, String body) {
    HttpClient browser =
        HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    try {
      HttpResponse<String> drawn =
          browser.send(
              HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                  .header("Content-Type", MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                  .POST(HttpRequest.BodyPublishers.ofString(body))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      if (!drawn.uri().getPath().equals(A_SCREEN_A_FORM_RETURNS_TO)) {
        drawnElsewhere.add(path + " drawn on " + drawn.uri().getPath());
      }
      return ResponseEntity.status(drawn.statusCode()).body(drawn.body());
    } catch (IOException unreachable) {
      throw new IllegalStateException(unreachable);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private static String urlOf(String text) {
    return URLEncoder.encode(text, UTF_8);
  }

  private String fixture(String f) {
    return "{\"testRunId\":\""
        + RUN
        + "\",\"merchantId\":\"merchant-nul\",\"ownerId\":\"o\",\"type\":\"card\",\"alias\":\"al\",\"card\":{\"brand\":\"VISA\",\"last4\":\"4242\",\"expMonth\":12,\"expYear\":2030,\"funding\":\"credit\"},\""
        + f
        + "\":\""
        + NUL_IN_JSON
        + "\"}";
  }

  private void probe(String name, Supplier<ResponseEntity<String>> request) {
    sent.add(name);
    ResponseEntity<String> answered;
    try {
      answered = request.get();
    } catch (RestClientException unanswered) {
      answeredAServerError.add(name + " " + unanswered);
      return;
    }
    if (answered.getStatusCode().is5xxServerError()) {
      answeredAServerError.add(name + " " + answered.getStatusCode().value());
    }
  }

  private ResponseEntity<String> raw(String method, String uri) {
    return http.method(HttpMethod.valueOf(method))
        .uri(URI.create("http://localhost:" + port + uri))
        .retrieve()
        .onStatus(s -> true, (q, r) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> json(String method, String uri, String body) {
    return http.method(HttpMethod.valueOf(method))
        .uri(URI.create("http://localhost:" + port + uri))
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .retrieve()
        .onStatus(s -> true, (q, r) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> form(String uri, String body) {
    return http.post()
        .uri(URI.create("http://localhost:" + port + uri))
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(body)
        .retrieve()
        .onStatus(s -> true, (q, r) -> {})
        .toEntity(String.class);
  }

  private static String withANulInside(String value) {
    String around = value.length() < 2 ? value + value : value;
    return around.charAt(0) + "\u0000" + around.substring(1);
  }

  private static ResponseEntity<String> setUp(String what, ResponseEntity<String> answered) {
    assertThat(answered.getStatusCode().is2xxSuccessful())
        .as("%s answered %s: %s", what, answered.getStatusCode().value(), answered.getBody())
        .isTrue();
    return answered;
  }

  private static String pem(String label, byte[] encoded) {
    String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encoded);
    return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----\n";
  }

  private static KeyPair aKeyPair() {
    try {
      KeyPairGenerator keys = KeyPairGenerator.getInstance("RSA");
      keys.initialize(2048);
      return keys.generateKeyPair();
    } catch (GeneralSecurityException refused) {
      throw new IllegalStateException(refused);
    }
  }

  private record ADeepRun(
      String provider,
      Map<String, Object> configuration,
      Map<String, String> fixtureProviderIds,
      Map<String, String> typedValues,
      List<String> freshEveryRequest,
      Map<String, String> aFinishedPayerPageSentInPlaceOf) {}
}
