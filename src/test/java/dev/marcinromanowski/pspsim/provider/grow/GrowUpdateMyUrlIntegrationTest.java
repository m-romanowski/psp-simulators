package dev.marcinromanowski.pspsim.provider.grow;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.PostgresBackedTest;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunHeader;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

class GrowUpdateMyUrlIntegrationTest extends PostgresBackedTest {

  private static final String THE_RUN = "grow-update-my-url-it";

  private static final String UPDATE_MY_URL =
      "/api/light/server/1.0/updateMyUrl?url=https%3A%2F%2Fnever.example%2Fhook";

  @LocalServerPort private int port;

  private RestClient http;

  @BeforeEach
  void aMerchantWithACallbackTargetAndNoCallbackSent() {
    http = RestClient.create("http://localhost:" + port);
    http.put()
        .uri("/__simulator/grow/config")
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            "{\"testRunId\":\""
                + THE_RUN
                + "\",\"accounts\":[{\"accountId\":\"merchant-1\",\"configuration\":"
                + "{\"userId\":\"update-my-url-user\",\"pageCode\":\"update-my-url-page\"}}],"
                + "\"webhooks\":[{\"accountId\":\"merchant-1\","
                + "\"url\":\"https://merchant.example/hook\"}]}")
        .retrieve()
        .toBodilessEntity();
  }

  @AfterEach
  void forgetTheRun() {
    http.post()
        .uri("/__simulator/grow/reset")
        .contentType(MediaType.APPLICATION_JSON)
        .body(Map.of("testRunId", THE_RUN, "scope", "TEST_RUN"))
        .retrieve()
        .toBodilessEntity();
  }

  @Test
  void a_url_no_callback_was_addressed_to_is_refused_on_the_wire_in_this_simulators_words() {
    ResponseEntity<String> answered =
        http.get()
            .uri(UPDATE_MY_URL)
            .header(TestRunHeader.NAME, THE_RUN)
            .retrieve()
            .onStatus(status -> true, (request, response) -> {})
            .toEntity(String.class);

    assertThat(answered.getStatusCode().value()).isEqualTo(422);
    assertThat(answered.getHeaders().getContentType())
        .isEqualTo(new MediaType("text", "plain", UTF_8));
    assertThat(answered.getBody()).contains("addressed no grow callback to that url");
  }

  @Test
  void the_refusal_is_on_grows_trail_as_a_refusal_and_not_as_a_failure_nothing_answered() {
    http.get()
        .uri(UPDATE_MY_URL)
        .header(TestRunHeader.NAME, THE_RUN)
        .retrieve()
        .onStatus(status -> true, (request, response) -> {})
        .toBodilessEntity();

    List<Map<String, Object>> trail =
        http.get()
            .uri("/__simulator/grow/audit?testRunId=" + THE_RUN)
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});

    assertThat(trail)
        .filteredOn(row -> "OUTBOUND_RESPONSE".equals(row.get("direction")))
        .filteredOn(row -> String.valueOf(row.get("path")).contains("updateMyUrl"))
        .singleElement()
        .satisfies(
            answered -> {
              assertThat(answered).containsEntry("status", 422);
              assertThat(answered).containsEntry("outcome", "FAILURE");
              assertThat(answered.get("refusal"))
                  .asInstanceOf(InstanceOfAssertFactories.map(String.class, Object.class))
                  .containsEntry("subject", "NO_OBJECT_WAS_NAMED");
            });
  }
}
