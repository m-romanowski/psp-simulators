package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfiguration;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.ClaimedMeanwhileException;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

class AutraBankingIdentityIntegrationTest extends PostgresBackedTest {

  private static final TestRunId RUN = TestRunId.of("autra-banking-identity-it");
  private static final TestRunId OTHER = TestRunId.of("autra-banking-identity-other-it");
  private static final String BANK = "550e8400-e29b-41d4-a716-446655440000";
  private static final String TENANT = "016a5e60-651e-471f-9dcb-5a32ad0a53c4";
  private static final String ANOTHER_BANK = "00000000-0000-0000-0000-000000000001";
  private static final String ANOTHER_TENANT = "00000000-0000-0000-0000-000000000002";
  private static final String SECRET = "synthetic-banking-secret";
  private static final String ACCOUNT = "merchant";

  @LocalServerPort private int port;
  @Autowired private AutraMerchants merchants;
  @Autowired private AutraSessions sessions;
  @Autowired private AutraProvider provider;
  @Autowired private UnitOfWork units;
  @Autowired private JdbcClient jdbc;

  private RestClient http;

  @BeforeEach
  void openTheClient() {
    http = RestClient.create("http://localhost:" + port);
  }

  @AfterEach
  void resetBothRuns() {
    reset(RUN);
    reset(OTHER);
  }

  @Test
  void identical_credentials_and_banking_ids_in_two_runs_have_independent_bearers_and_reset() {
    Map<String, String> declared = banking("banking-client", BANK, TENANT);
    assertThat(configure(RUN, List.of(account(ACCOUNT, declared))).getStatusCode().value())
        .isEqualTo(200);
    assertThat(configure(OTHER, List.of(account(ACCOUNT, declared))).getStatusCode().value())
        .isEqualTo(200);

    String first = token(RUN, "banking-client");
    String second = token(OTHER, "banking-client");

    assertThat(first).isNotEqualTo(second);
    assertThat(sessions.accessToken(first).orElseThrow().testRunId()).isEqualTo(RUN);
    assertThat(sessions.accessToken(second).orElseThrow().testRunId()).isEqualTo(OTHER);
    assertThat(merchants.ofTheBankingAccount(RUN, BANK).orElseThrow().banking())
        .isEqualTo(new AutraBankingIdentity(BANK, TENANT));
    assertThat(merchants.ofTheTenant(OTHER, TENANT).orElseThrow().testRunId()).isEqualTo(OTHER);

    reset(RUN);

    assertThat(sessions.accessToken(first)).isEmpty();
    assertThat(sessions.accessToken(second)).isPresent();
    assertThat(merchants.find(RUN, ACCOUNT)).isPresent();
    assertThat(merchants.find(OTHER, ACCOUNT)).isPresent();
  }

  @Test
  void a_banking_account_without_its_document_or_its_owner_is_refused_and_stores_nothing() {
    Map<String, String> noDocument = new LinkedHashMap<>(banking("banking-client", BANK, TENANT));
    noDocument.remove("documentId");
    Map<String, String> noOwner = new LinkedHashMap<>(banking("banking-client", BANK, TENANT));
    noOwner.remove("ownerId");

    ResponseEntity<String> withoutDocument = configure(RUN, List.of(account(ACCOUNT, noDocument)));
    ResponseEntity<String> withoutOwner = configure(RUN, List.of(account(ACCOUNT, noOwner)));

    assertThat(withoutDocument.getStatusCode().value()).isEqualTo(422);
    assertThat(withoutDocument.getBody())
        .contains(
            "accounts[0].configuration.documentId is required by provider autra, because it names"
                + " the acquiring merchant and is the userDocument Autra sends in every Pix"
                + " Banking reversal event");
    assertThat(withoutOwner.getStatusCode().value()).isEqualTo(422);
    assertThat(withoutOwner.getBody())
        .contains(
            "accounts[0].configuration.ownerId is required together with bankingAccountUuid and"
                + " tenantId, because Autra sends it in every Pix Banking reversal event");
    assertThat(merchants.find(RUN, ACCOUNT)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"bankingAccountUuid", "tenantId"})
  void a_conflicting_patch_keeps_the_existing_configuration_unchanged(String colliding) {
    Map<String, String> original = banking("original-client", BANK, TENANT);
    assertThat(configure(RUN, List.of(account(ACCOUNT, original))).getStatusCode().value())
        .isEqualTo(200);
    Map<String, String> conflicting =
        new LinkedHashMap<>(
            banking(
                "second-client",
                colliding.equals("bankingAccountUuid") ? BANK : ANOTHER_BANK,
                colliding.equals("tenantId") ? TENANT : ANOTHER_TENANT));
    conflicting.put("documentId", "98765432000110");

    ResponseEntity<String> refused = configure(RUN, List.of(account("second", conflicting)));

    assertThat(refused.getStatusCode().value()).isEqualTo(422);
    assertThat(refused.getBody()).contains(colliding, "already configured");
    assertThat(merchants.find(RUN, "second")).isEmpty();
    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().clientId()).isEqualTo("original-client");
    assertThat(merchants.ofTheBankingAccount(RUN, BANK).orElseThrow().accountId())
        .isEqualTo(ACCOUNT);
  }

  @ParameterizedTest
  @ValueSource(strings = {"bankingAccountUuid", "tenantId"})
  void a_banking_identity_claimed_after_parsing_rolls_back_the_whole_merchant_write(
      String colliding) {
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking("original-client", BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);
    var pending =
        provider.parse(
            new ProviderConfiguration(
                RUN,
                List.of(
                    new ConfiguredAccount(
                        ACCOUNT, banking("replacement-client", ANOTHER_BANK, ANOTHER_TENANT))),
                List.of(),
                List.of(),
                Map.of()));
    Map<String, String> claimed =
        banking(
            "winner-client",
            colliding.equals("bankingAccountUuid")
                ? ANOTHER_BANK
                : "00000000-0000-0000-0000-000000000003",
            colliding.equals("tenantId") ? ANOTHER_TENANT : "00000000-0000-0000-0000-000000000004");
    assertThat(configure(RUN, List.of(account("winner", claimed))).getStatusCode().value())
        .isEqualTo(200);

    assertThatThrownBy(
            () ->
                units.keepingOnly(
                    kept -> kept,
                    () -> {
                      pending.store();
                      return true;
                    }))
        .isInstanceOf(ClaimedMeanwhileException.class);

    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().clientId()).isEqualTo("original-client");
    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().banking())
        .isEqualTo(new AutraBankingIdentity(BANK, TENANT));
    assertThat(merchants.find(RUN, "winner")).isPresent();
  }

  @Test
  void two_accounts_can_exchange_their_banking_identities_in_one_atomic_patch() {
    Map<String, String> first = banking("first-client", BANK, TENANT);
    Map<String, String> second = banking("second-client", ANOTHER_BANK, ANOTHER_TENANT);
    assertThat(
            configure(RUN, List.of(account("first", first), account("second", second)))
                .getStatusCode()
                .value())
        .isEqualTo(200);

    assertThat(
            configure(RUN, List.of(account("first", second), account("second", first)))
                .getStatusCode()
                .value())
        .isEqualTo(200);

    assertThat(merchants.ofTheBankingAccount(RUN, BANK).orElseThrow().accountId())
        .isEqualTo("second");
    assertThat(merchants.ofTheTenant(RUN, ANOTHER_TENANT).orElseThrow().accountId())
        .isEqualTo("first");
  }

  @Test
  void the_acquiring_document_can_change_without_losing_the_banking_identity() {
    Map<String, String> banking = banking("banking-client", BANK, TENANT);
    assertThat(configure(RUN, List.of(account(ACCOUNT, banking))).getStatusCode().value())
        .isEqualTo(200);
    Map<String, String> both = new LinkedHashMap<>(banking);
    both.put("documentId", "12345678000190");
    assertThat(configure(RUN, List.of(account(ACCOUNT, both))).getStatusCode().value())
        .isEqualTo(200);
    String bearer = token(RUN, "banking-client");
    ResponseEntity<String> opened =
        http.post()
            .uri("/v1/acquiring/payments/initialize")
            .header("Authorization", "Bearer " + bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("documentId", "12345678000190"))
            .retrieve()
            .toEntity(String.class);
    assertThat(opened.getStatusCode().value()).isEqualTo(200);
    assertThat(opened.getBody()).contains("transactionalToken");

    assertThat(configure(RUN, List.of(account(ACCOUNT, banking))).getStatusCode().value())
        .isEqualTo(200);
    assertThat(merchants.find(RUN, ACCOUNT).orElseThrow().documentId()).isEqualTo("75206307872768");
    assertThat(merchants.ofTheRunHolding(RUN, "12345678000190")).isEmpty();
    assertThat(merchants.ofTheTenant(RUN, TENANT).orElseThrow().accountId()).isEqualTo(ACCOUNT);
  }

  @ParameterizedTest
  @ValueSource(strings = {"banking_account_uuid", "tenant_id"})
  void the_store_refuses_an_incomplete_or_noncanonical_banking_identity(String column) {
    assertThat(
            configure(RUN, List.of(account(ACCOUNT, banking("banking-client", BANK, TENANT))))
                .getStatusCode()
                .value())
        .isEqualTo(200);

    assertThatThrownBy(
            () ->
                jdbc.sql("update autra_merchant set " + column + " = null where test_run_id = ?")
                    .param(RUN.value())
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(
            () ->
                jdbc.sql(
                        "update autra_merchant set "
                            + column
                            + " = '1-1-1-1-1' where test_run_id = ?")
                    .param(RUN.value())
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void the_store_refuses_an_account_without_a_document() {
    assertThat(
            configure(
                    RUN,
                    List.of(
                        account(
                            ACCOUNT,
                            Map.of(
                                "clientId",
                                "acquiring-client",
                                "clientSecret",
                                SECRET,
                                "documentId",
                                "123"))))
                .getStatusCode()
                .value())
        .isEqualTo(200);

    assertThatThrownBy(
            () ->
                jdbc.sql("update autra_merchant set document_id = null where test_run_id = ?")
                    .param(RUN.value())
                    .update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void an_unknown_banking_route_gets_the_banking_envelope_and_a_neighbouring_prefix_does_not() {
    ResponseEntity<String> banking =
        request(HttpMethod.GET, "/v1/banking/not-served", RUN, "unissued");
    assertThat(banking.getStatusCode().value()).isEqualTo(404);
    assertThat(banking.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
    assertThat(banking.getBody()).contains("\"code\":\"NOT_FOUND\"");

    ResponseEntity<String> neighbour =
        request(HttpMethod.GET, "/v1/banking-other/not-served", RUN, "unissued");
    assertThat(neighbour.getStatusCode().value()).isEqualTo(404);
    assertThat(String.valueOf(neighbour.getBody())).doesNotContain("This Banking address");
  }

  @Test
  void a_nul_in_the_client_id_gets_the_answer_an_unknown_client_gets() {
    configure(RUN, List.of(account(ACCOUNT, banking("identity-client", BANK, TENANT))));
    ResponseEntity<String> unknown = tokenAnswer("nobody");
    assertThat(unknown.getStatusCode().value()).isEqualTo(400);
    for (String client : List.of("identity" + (char) 0 + "client", (char) 0 + "identity-client")) {
      ResponseEntity<String> nul = tokenAnswer(client);
      assertThat(nul.getStatusCode()).isEqualTo(unknown.getStatusCode());
      assertThat(nul.getBody()).isEqualTo(unknown.getBody());
    }
  }

  @Test
  void a_nul_in_a_configured_credential_is_refused_at_configuration() {
    String nul = String.valueOf((char) 0);
    for (String property : List.of("clientId", "clientSecret", "webhookSecret")) {
      for (String value : List.of("w".repeat(32) + nul, nul + "w".repeat(32))) {
        Map<String, String> configuration =
            new LinkedHashMap<>(banking("identity-client", BANK, TENANT));
        configuration.put(property, value);
        ResponseEntity<String> refused = configure(RUN, List.of(account(ACCOUNT, configuration)));
        assertThat(refused.getStatusCode().value()).as(property).isEqualTo(422);
        assertThat(refused.getBody())
            .as(property)
            .contains(
                "configuration."
                    + property
                    + " contains a NUL character (U+0000), and no PostgreSQL text column this simulator keeps a value in can hold one");
      }
    }
    assertThat(merchants.find(RUN, ACCOUNT)).isEmpty();
  }

  private ResponseEntity<String> tokenAnswer(String client) {
    return http.post()
        .uri("/v1/oauth/token?grant_type=client_credentials")
        .header(TestRunHeader.NAME, RUN.value())
        .header("Authorization", AutraWire.basic(client, SECRET))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private ResponseEntity<String> configure(TestRunId run, List<Map<String, Object>> accounts) {
    return http.put()
        .uri("/__simulator/autra/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", run.value(), "accounts", accounts))
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private String token(TestRunId run, String client) {
    ResponseEntity<String> answer =
        http.post()
            .uri("/v1/oauth/token?grant_type=client_credentials")
            .header(TestRunHeader.NAME, run.value())
            .header("Authorization", AutraWire.basic(client, SECRET))
            .retrieve()
            .toEntity(String.class);
    assertThat(answer.getStatusCode().value()).isEqualTo(200);
    return AutraJsonReader.objectIn(String.valueOf(answer.getBody()))
        .orElseThrow()
        .text("accessToken")
        .orElseThrow();
  }

  private ResponseEntity<String> request(
      HttpMethod method, String path, TestRunId run, String bearer) {
    return http.method(method)
        .uri(path)
        .header(TestRunHeader.NAME, run.value())
        .header("Authorization", "Bearer " + bearer)
        .retrieve()
        .onStatus(status -> true, (sent, received) -> {})
        .toEntity(String.class);
  }

  private void reset(TestRunId run) {
    http.post()
        .uri("/__simulator/autra/reset")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", run.value()))
        .retrieve()
        .toBodilessEntity();
  }

  private static Map<String, Object> account(String name, Map<String, String> configuration) {
    return Map.of("accountId", name, "configuration", configuration);
  }

  private static Map<String, String> banking(String client, String bank, String tenant) {
    return Map.of(
        "clientId",
        client,
        "clientSecret",
        SECRET,
        "bankingAccountUuid",
        bank,
        "tenantId",
        tenant,
        "documentId",
        AutraBankingOwners.documentOf(bank),
        "ownerId",
        "owner-0001");
  }
}
