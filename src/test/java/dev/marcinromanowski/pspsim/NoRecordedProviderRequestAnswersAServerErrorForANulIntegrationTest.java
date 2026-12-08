package dev.marcinromanowski.pspsim;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.ThisSimulatorsOwnAddresses;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.credentials.ProviderAccounts;
import dev.marcinromanowski.pspsim.kernel.smoke.Applicability;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckRequest;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckResponse;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckTransport;
import dev.marcinromanowski.pspsim.kernel.smoke.CompatibilityChecks;
import dev.marcinromanowski.pspsim.kernel.smoke.ContractCheck;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeNamespace;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderWireRoutes;
import dev.marcinromanowski.pspsim.kernel.spi.ResetScope;
import dev.marcinromanowski.pspsim.kernel.spi.RunResets;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRuns;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NoRecordedProviderRequestAnswersAServerErrorForANulIntegrationTest
    extends PostgresBackedTest {

  private static final Duration A_REQUEST_WAITS_NO_LONGER = Duration.ofSeconds(10);

  private static final int THE_FIRST_SERVER_ERROR = 500;

  private static final int THE_CONTAINERS_REFUSAL = 400;

  private static final String THE_CONTAINERS_OWN_ERROR_PAGE = "<title>HTTP Status 400";

  private static final int NO_POSITION = -1;

  private static final String EVERY_TABLE =
      """
      select table_name from information_schema.tables
      where table_schema = current_schema() and table_type = 'BASE TABLE'
      order by table_name
      """;

  @LocalServerPort private int port;

  @Autowired private CompatibilityChecks checks;

  @Autowired private ProviderRegistry providers;

  @Autowired private ProviderAccounts accounts;

  @Autowired private RunResets resets;

  @Autowired private TestRuns runs;

  @Autowired private AuditTrail trail;

  @Autowired private JsonMapper json;

  @Autowired private JdbcClient jdbc;

  private final HttpClient wire =
      HttpClient.newBuilder()
          .connectTimeout(A_REQUEST_WAITS_NO_LONGER)
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  private final List<ARecordedWireRequest> recorded = new ArrayList<>();

  private final List<String> serverErrors = new ArrayList<>();

  private final List<String> rerunsThatDidNotReproduceTheRecording = new ArrayList<>();

  private final List<String> pathSegmentsTheContainerLetThrough = new ArrayList<>();

  private final Map<ProviderId, Integer> nulReplaysSentFor = new LinkedHashMap<>();

  private int replaysSent;

  private int pathSegmentsProbed;

  private Map<String, Long> theRowsBeforeTheSweep = Map.of();

  @BeforeEach
  void theSmokeRunHoldsNothingBeforeTheSweep() {
    forgetTheSmokeRun();
    theRowsBeforeTheSweep = theRowsEveryTableHolds();
  }

  @AfterEach
  void nothingTheSweepWroteOutlivesIt() {
    forgetTheSmokeRun();
    assertThat(theRowsEveryTableHolds())
        .as(
            "the rows every table holds once the sweep removed its run, against the rows they"
                + " held before it started: a row a replay wrote and nobody removed is read by"
                + " every test that counts rows after this one")
        .containsExactlyEntriesOf(theRowsBeforeTheSweep);
  }

  @Test
  void no_provider_request_a_check_sends_answers_a_server_error_with_a_nul_inside_one_value() {
    for (ContractCheck check : checks.all()) {
      if (check.applicability() instanceof Applicability.DoesNotApply) {
        continue;
      }
      List<ARecordedWireRequest> sentByTheCheck =
          ran(check, List.of(), NO_POSITION, NO_POSITION).theProviderRequests();
      recorded.addAll(sentByTheCheck);
      ran(check, sentByTheCheck, NO_POSITION, NO_POSITION);
      for (int position = 0; position < sentByTheCheck.size(); position++) {
        int places = theReplays().of(sentByTheCheck.get(position)).size();
        for (int place = 0; place < places; place++) {
          ran(check, sentByTheCheck, position, place);
        }
      }
    }
    for (ARecordedWireRequest request : recorded) {
      probedEverySegmentOfThePathOf(request);
    }

    assertThat(theProvidersNoReplayWasSentFor())
        .as(
            "provider modules whose compatibility checks send no provider request with a value"
                + " this sweep can place a NUL in, so nothing of theirs is swept: a module is"
                + " covered once one of its checks sends one")
        .isEmpty();
    assertThat(serverErrors)
        .as(
            "provider requests a compatibility check sends, each answered with a server error"
                + " once a NUL was placed inside one value, with the request that reproduces it")
        .isEmpty();
    assertThat(rerunsThatDidNotReproduceTheRecording)
        .as(
            "requests a rerun of a check sent unmodified and that were not answered with the"
                + " status the recording was answered with, so a NUL replay after them did not"
                + " meet the state the recording met")
        .isEmpty();
    assertThat(replaysSent)
        .as(
            "the replays sent, against one unmodified replay of every recorded provider request"
                + " and one NUL replay of every query parameter, form field and JSON string it"
                + " carries, counted from the recording")
        .isEqualTo(theReplaysTheRecordingCallsFor());
    assertThat(pathSegmentsTheContainerLetThrough)
        .as(
            "path segments of a recorded provider route the servlet container let a NUL through"
                + " in, which this sweep does not replay because the container has always"
                + " refused one there with its own error page")
        .isEmpty();
    assertThat(pathSegmentsProbed)
        .as("the path segments probed, against the segments of every recorded provider route")
        .isEqualTo(theSegmentsOfEveryRecordedRoute());
  }

  private TheNulReplaysOfARequest theReplays() {
    return new TheNulReplaysOfARequest(json);
  }

  private ARun ran(
      ContractCheck check, List<ARecordedWireRequest> recording, int replacing, int place) {
    forget(check.provider());
    ARun run = new ARun(check, recording, replacing, place);
    try {
      check.observe(new SmokeNamespace(run));
    } catch (RuntimeException failed) {
      if (!run.theNulReplayWasSent) {
        throw new AssertionError(
            "check "
                + check.operation()
                + " failed before the request this run was for, so the sweep could not record or"
                + " replay it",
            failed);
      }
    }
    forget(check.provider());
    if (replacing != NO_POSITION && !run.theNulReplayWasSent) {
      throw new AssertionError(
          "check "
              + check.operation()
              + " ended on a rerun without sending provider request "
              + replacing
              + " of its recording, so the NUL replay of it was never sent");
    }
    return run;
  }

  private static final class TheRunEndsAtItsNulReplay extends RuntimeException {

    private static final long serialVersionUID = 1L;

    TheRunEndsAtItsNulReplay() {
      super("a rerun ends at the NUL replay it was started for", null, false, false);
    }
  }

  private final class ARun implements CheckTransport {

    private final ContractCheck check;

    private final List<ARecordedWireRequest> recording;

    private final int replacing;

    private final int place;

    private final List<ARecordedWireRequest> providerRequests = new ArrayList<>();

    private boolean theNulReplayWasSent;

    ARun(ContractCheck check, List<ARecordedWireRequest> recording, int replacing, int place) {
      this.check = check;
      this.recording = List.copyOf(recording);
      this.replacing = replacing;
      this.place = place;
    }

    List<ARecordedWireRequest> theProviderRequests() {
      return List.copyOf(providerRequests);
    }

    @Override
    public CheckResponse send(CheckRequest request) {
      if (theNulReplayWasSent) {
        throw new TheRunEndsAtItsNulReplay();
      }
      String route = ARecordedWireRequest.theRouteOf(request.path());
      if (ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt(route)) {
        return overTheWire(request.method(), request.path(), request.headers(), request.body());
      }
      ARecordedWireRequest asTheCheckSendsIt =
          new ARecordedWireRequest(theOwnerOf(route).id(), request, NO_POSITION);
      int position = providerRequests.size();
      if (position == replacing) {
        return theNulReplayOf(asTheCheckSendsIt);
      }
      CheckResponse answered =
          overTheWire(request.method(), request.path(), request.headers(), request.body());
      providerRequests.add(
          new ARecordedWireRequest(asTheCheckSendsIt.provider(), request, answered.status()));
      if (recording.isEmpty()) {
        if (answered.status() >= THE_FIRST_SERVER_ERROR) {
          serverErrors.add(
              "the recording of check "
                  + check.operation()
                  + ": "
                  + asTheCheckSendsIt.said()
                  + " answered "
                  + answered.status()
                  + " before any NUL was placed in it");
        }
        return answered;
      }
      if (replacing == NO_POSITION) {
        replaysSent++;
      }
      if (position >= recording.size()
          || answered.status() != recording.get(position).answeredWith()) {
        rerunsThatDidNotReproduceTheRecording.add(
            "check "
                + check.operation()
                + ", provider request "
                + position
                + ": "
                + asTheCheckSendsIt.said()
                + " answered "
                + answered.status()
                + " where the recording was answered "
                + (position >= recording.size()
                    ? "nothing, because it sent no such request"
                    : recording.get(position).answeredWith()));
      }
      return answered;
    }

    private SimulatorProvider theOwnerOf(String route) {
      return ProviderWireRoutes.theDeepestClaimOn(providers.modules(), route)
          .orElseThrow(
              () ->
                  new AssertionError(
                      "check "
                          + check.operation()
                          + " dialled "
                          + route
                          + ", which neither this simulator nor any provider module claims"));
    }

    private CheckResponse theNulReplayOf(ARecordedWireRequest asTheCheckSendsIt) {
      ANulReplay replay = theReplays().of(asTheCheckSendsIt).get(place);
      CheckResponse answered =
          overTheWire(replay.method(), replay.path(), replay.headers(), replay.body());
      replaysSent++;
      nulReplaysSentFor.merge(asTheCheckSendsIt.provider(), 1, Integer::sum);
      theNulReplayWasSent = true;
      if (answered.status() >= THE_FIRST_SERVER_ERROR) {
        serverErrors.add(
            "check "
                + check.operation()
                + ", a NUL inside "
                + replay.where()
                + " of "
                + asTheCheckSendsIt.said()
                + " answered "
                + answered.status()
                + ":\n"
                + replay.reproduction());
      }
      return answered;
    }
  }

  private void probedEverySegmentOfThePathOf(ARecordedWireRequest request) {
    String route = request.route();
    String query = request.query();
    for (int from = route.indexOf('/'); from >= 0; from = route.indexOf('/', from + 1)) {
      int to = route.indexOf('/', from + 1);
      String segment = route.substring(from + 1, to < 0 ? route.length() : to);
      if (segment.isEmpty()) {
        continue;
      }
      String probed =
          route.substring(0, from + 1)
              + TheNulReplaysOfARequest.withANulInside(segment).replace("\u0000", "%00")
              + (to < 0 ? "" : route.substring(to))
              + (query == null ? "" : "?" + query);
      CheckResponse answered =
          overTheWire(request.method(), probed, request.headers(), request.body());
      pathSegmentsProbed++;
      if (answered.status() != THE_CONTAINERS_REFUSAL
          || !answered.body().contains(THE_CONTAINERS_OWN_ERROR_PAGE)) {
        pathSegmentsTheContainerLetThrough.add(
            request.method() + " " + probed + " answered " + answered.status());
      }
    }
  }

  private List<ProviderId> theProvidersNoReplayWasSentFor() {
    List<ProviderId> unswept = new ArrayList<>();
    for (SimulatorProvider module : providers.modules()) {
      if (nulReplaysSentFor.getOrDefault(module.id(), 0) == 0) {
        unswept.add(module.id());
      }
    }
    return List.copyOf(unswept);
  }

  private int theReplaysTheRecordingCallsFor() {
    int replays = 0;
    for (ARecordedWireRequest request : recorded) {
      replays++;
      String query = request.query();
      if (query != null) {
        replays += theValuesIn(query);
      }
      String body = request.body();
      if (body != null && TheNulReplaysOfARequest.isAForm(request)) {
        replays += theValuesIn(body);
      }
      if (body != null && TheNulReplaysOfARequest.isJson(request)) {
        replays += theStringsIn(json.readTree(body));
      }
    }
    return replays;
  }

  private static int theValuesIn(String pairs) {
    MultiValueMap<String, String> parameters =
        UriComponentsBuilder.newInstance().query(pairs).build().getQueryParams();
    int values = 0;
    for (List<String> named : parameters.values()) {
      values += named.size();
    }
    return values;
  }

  private static int theStringsIn(JsonNode node) {
    if (node.isString()) {
      return 1;
    }
    int strings = 0;
    for (JsonNode inside : node.values()) {
      strings += theStringsIn(inside);
    }
    return strings;
  }

  private int theSegmentsOfEveryRecordedRoute() {
    int segments = 0;
    for (ARecordedWireRequest request : recorded) {
      for (String segment : request.route().split("/", -1)) {
        if (!segment.isEmpty()) {
          segments++;
        }
      }
    }
    return segments;
  }

  private void forget(ProviderId provider) {
    SimulatorProvider module =
        providers
            .find(provider.value())
            .orElseThrow(() -> new AssertionError("no module is registered as " + provider));
    for (String accountId : accounts.identitiesOf(provider, SmokeNamespace.RUN)) {
      overTheWire(
          "DELETE",
          SmokeNamespace.CONTROL_ROUTES
              + provider.value()
              + "/config/accounts/"
              + URLEncoder.encode(accountId, UTF_8).replace("+", "%20")
              + "?"
              + SmokeNamespace.FIELD
              + "="
              + SmokeNamespace.RUN.value(),
          Map.of(),
          null);
    }
    resets.ofOne(module, SmokeNamespace.RUN, ResetScope.TEST_RUN);
    trail.clear(provider, SmokeNamespace.RUN);
    trail.clear(provider, TestRunId.UNKNOWN);
  }

  private void forgetTheSmokeRun() {
    for (SimulatorProvider module : providers.modules()) {
      forget(module.id());
    }
    runs.forget(SmokeNamespace.RUN);
  }

  private Map<String, Long> theRowsEveryTableHolds() {
    Map<String, Long> rows = new LinkedHashMap<>();
    for (String table : jdbc.sql(EVERY_TABLE).query(String.class).list()) {
      rows.put(
          table,
          jdbc.sql("select count(*) from \"" + table.replace("\"", "\"\"") + "\"")
              .query(Long.class)
              .single());
    }
    return rows;
  }

  private CheckResponse overTheWire(
      String method, String path, Map<String, String> headers, @Nullable String body) {
    HttpRequest.Builder built =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(A_REQUEST_WAITS_NO_LONGER)
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body, UTF_8));
    headers.forEach(built::header);
    try {
      HttpResponse<String> answered =
          wire.send(built.build(), HttpResponse.BodyHandlers.ofString(UTF_8));
      return new CheckResponse(answered.statusCode(), answered.headers().map(), answered.body());
    } catch (IOException unreachable) {
      throw new IllegalStateException(
          "the simulator did not answer " + method + " " + path, unreachable);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(
          "interrupted while sending " + method + " " + path, interrupted);
    }
  }
}
