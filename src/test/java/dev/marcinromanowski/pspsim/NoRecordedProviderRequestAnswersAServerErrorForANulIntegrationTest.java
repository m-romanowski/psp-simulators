package dev.marcinromanowski.pspsim;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.ThisSimulatorsOwnAddresses;
import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.smoke.Applicability;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckRequest;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckResponse;
import dev.marcinromanowski.pspsim.kernel.smoke.CheckTransport;
import dev.marcinromanowski.pspsim.kernel.smoke.CompatibilityChecks;
import dev.marcinromanowski.pspsim.kernel.smoke.ContractCheck;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeNamespace;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeRunner;
import dev.marcinromanowski.pspsim.kernel.smoke.SmokeVerdict;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurations;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderRegistry;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderWireRoutes;
import dev.marcinromanowski.pspsim.kernel.spi.ResetScope;
import dev.marcinromanowski.pspsim.kernel.spi.RunResets;
import dev.marcinromanowski.pspsim.kernel.spi.SimulatorProvider;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRuns;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NoRecordedProviderRequestAnswersAServerErrorForANulIntegrationTest
    extends PostgresBackedTest {

  private static final Duration A_REQUEST_WAITS_NO_LONGER = Duration.ofSeconds(10);

  private static final int THE_FIRST_SERVER_ERROR = 500;

  private static final int THE_CONTAINERS_REFUSAL = 400;

  private static final String THE_CONTAINERS_OWN_ERROR_PAGE =
      "<title>HTTP Status 400 – Bad Request</title>";

  private static final int NO_POSITION = -1;

  private static final String EVERY_TABLE =
      """
      select table_name from information_schema.tables
      where table_schema = current_schema() and table_type = 'BASE TABLE'
      order by table_name
      """;

  @LocalServerPort private int port;

  @Autowired private CompatibilityChecks checks;

  @Autowired private SmokeRunner smoke;

  @Autowired private ProviderRegistry providers;

  @Autowired private ProviderConfigurations configurations;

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

  private final List<String> checksTheRecordingDidNotPass = new ArrayList<>();

  private final List<String> rerunsThatDidNotReproduceTheRecording = new ArrayList<>();

  private final List<String> pathSegmentsTheContainerLetThrough = new ArrayList<>();

  private final Map<ProviderId, Map<Integer, Integer>> theStatusesNulReplaysOf =
      new LinkedHashMap<>();

  private int replaysSent;

  private int pathSegmentsProbed;

  private TheNulReplaysOfARequest replays;

  private Map<String, Long> theRowsBeforeTheSweep;

  private record AnExchange(ARecordedWireRequest request, int answeredWith) {}

  @BeforeEach
  void theSmokeRunHoldsNothingBeforeTheSweep() {
    replays = new TheNulReplaysOfARequest(json);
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
      List<AnExchange> recording = ran(check, List.of(), NO_POSITION, NO_POSITION, "").exchanges();
      for (AnExchange exchange : recording) {
        recorded.add(exchange.request());
      }
      ran(check, recording, NO_POSITION, NO_POSITION, "");
      for (int position = 0; position < recording.size(); position++) {
        List<ANulReplay> ofTheRecording = replays.of(recording.get(position).request());
        for (int place = 0; place < ofTheRecording.size(); place++) {
          ran(check, recording, position, place, ofTheRecording.get(place).where());
        }
      }
    }
    for (ARecordedWireRequest request : theRequestsOfDistinctRoutes()) {
      probedEverySegmentOfThePathOf(request);
    }

    System.out.println(
        "recorded provider requests "
            + recorded.size()
            + ", replays sent "
            + replaysSent
            + ", path segments probed "
            + pathSegmentsProbed
            + ", the statuses the NUL replays were answered with, by provider: "
            + theStatusesNulReplaysOf);
    assertThat(checksTheRecordingDidNotPass)
        .as(
            "compatibility checks whose recording did not pass as the smoke runner judges it, so"
                + " the requests recorded from them are not the ones the check is built to send")
        .isEmpty();
    assertThat(theProvidersNoReplayWasSentFor())
        .as(
            "provider modules whose compatibility checks send no provider request with a value"
                + " this sweep can place a NUL in, so nothing of theirs is swept: a module is"
                + " covered once one of its checks sends one")
        .isEmpty();
    assertThat(serverErrors)
        .as(
            "requests answered with a server error once a NUL was placed inside one value of a"
                + " provider request a compatibility check sends, or after it, with the request"
                + " that reproduces it")
        .isEmpty();
    assertThat(rerunsThatDidNotReproduceTheRecording)
        .as(
            "requests a rerun of a check sent before its NUL replay that were not answered as"
                + " the recording was, or a replay that does not stand where the recording put it,"
                + " so the NUL replay did not meet the state the recording met")
        .isEmpty();
    assertThat(replaysSent)
        .as(
            "the replays sent, against one unmodified replay of every recorded provider request"
                + " and one NUL replay of every Basic credential, parameter name, parameter value,"
                + " JSON key and JSON string it carries, counted from the recording")
        .isEqualTo(theReplaysTheRecordingCallsFor());
    assertThat(pathSegmentsTheContainerLetThrough)
        .as(
            "path segments of a recorded provider route the servlet container let a NUL through"
                + " in, which this sweep does not replay because the container has always"
                + " refused one there with its own error page")
        .isEmpty();
    assertThat(pathSegmentsProbed)
        .as("the path segments probed, against the segments of every distinct recorded route")
        .isEqualTo(theSegmentsOfEveryDistinctRecordedRoute());
  }

  private ARun ran(
      ContractCheck check, List<AnExchange> recording, int replacing, int place, String where) {
    forget(check.provider());
    ARun run = new ARun(check, recording, replacing, place, where);
    SmokeVerdict verdict = smoke.run(List.of(check), new SmokeNamespace(run)).verdicts().get(0);
    if (replacing == NO_POSITION && !(verdict instanceof SmokeVerdict.Passed)) {
      if (recording.isEmpty()) {
        checksTheRecordingDidNotPass.add(check.operation() + ": " + verdict);
      } else {
        rerunsThatDidNotReproduceTheRecording.add(
            "the unmodified rerun of check " + check.operation() + ": " + verdict);
      }
    }
    if (replacing != NO_POSITION && !run.theNulReplayWasSent) {
      throw new AssertionError(
          "check "
              + check.operation()
              + " ended on a rerun without sending provider request "
              + replacing
              + " of its recording, so the NUL replay of it was never sent: "
              + verdict);
    }
    return run;
  }

  private final class ARun implements CheckTransport {

    private final ContractCheck check;

    private final List<AnExchange> recording;

    private final int replacing;

    private final int place;

    private final String where;

    private final List<AnExchange> exchanges = new ArrayList<>();

    private boolean theNulReplayWasSent;

    ARun(ContractCheck check, List<AnExchange> recording, int replacing, int place, String where) {
      this.check = check;
      this.recording = List.copyOf(recording);
      this.replacing = replacing;
      this.place = place;
      this.where = where;
    }

    List<AnExchange> exchanges() {
      return List.copyOf(exchanges);
    }

    @Override
    public CheckResponse send(CheckRequest request) {
      String route = ARecordedWireRequest.theRouteOf(request.path());
      if (theNulReplayWasSent) {
        return afterTheNulReplay(request);
      }
      if (ThisSimulatorsOwnAddresses.thisSimulatorAnswersIt(route)) {
        return overTheWire(request.method(), request.path(), request.headers(), request.body());
      }
      ARecordedWireRequest asTheCheckSendsIt =
          new ARecordedWireRequest(theOwnerOf(route).id(), request);
      int position = exchanges.size();
      if (position == replacing) {
        return theNulReplayOf(asTheCheckSendsIt);
      }
      CheckResponse answered =
          overTheWire(request.method(), request.path(), request.headers(), request.body());
      exchanges.add(new AnExchange(asTheCheckSendsIt, answered.status()));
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

    private CheckResponse afterTheNulReplay(CheckRequest request) {
      CheckResponse answered =
          answeredOnceTheNulWasSent(
              request.method(), request.path(), request.headers(), request.body());
      if (answered.status() >= THE_FIRST_SERVER_ERROR) {
        serverErrors.add(
            "check "
                + check.operation()
                + ", after its NUL replay of "
                + where
                + " in provider request "
                + replacing
                + ": "
                + request.method()
                + " "
                + request.path()
                + " answered "
                + answered.status());
      }
      return answered;
    }

    private CheckResponse answeredOnceTheNulWasSent(
        String method, String path, Map<String, String> headers, @Nullable String body) {
      try {
        return overTheWire(method, path, headers, body);
      } catch (IllegalStateException unanswered) {
        serverErrors.add(
            "check "
                + check.operation()
                + ", once its NUL replay of "
                + where
                + " in provider request "
                + replacing
                + " was sent: "
                + unanswered.getMessage());
        throw unanswered;
      }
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
      theNulReplayWasSent = true;
      replaysSent++;
      List<ANulReplay> ofThisRun = replays.of(asTheCheckSendsIt);
      if (place >= ofThisRun.size() || !ofThisRun.get(place).where().equals(where)) {
        rerunsThatDidNotReproduceTheRecording.add(
            "check "
                + check.operation()
                + ", provider request "
                + replacing
                + ": "
                + asTheCheckSendsIt.said()
                + " carries no value where the recording carried the one its NUL replay of "
                + where
                + " was placed in");
        return overTheWire(
            asTheCheckSendsIt.method(),
            asTheCheckSendsIt.path(),
            asTheCheckSendsIt.headers(),
            asTheCheckSendsIt.body());
      }
      ANulReplay replay = ofThisRun.get(place);
      CheckResponse answered =
          answeredOnceTheNulWasSent(
              replay.method(), replay.path(), replay.headers(), replay.body());
      theStatusesNulReplaysOf
          .computeIfAbsent(asTheCheckSendsIt.provider(), provider -> new TreeMap<>())
          .merge(answered.status(), 1, Integer::sum);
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

  private List<ARecordedWireRequest> theRequestsOfDistinctRoutes() {
    Set<String> probed = new LinkedHashSet<>();
    List<ARecordedWireRequest> distinct = new ArrayList<>();
    for (ARecordedWireRequest request : recorded) {
      if (probed.add(request.method() + " " + request.route())) {
        distinct.add(request);
      }
    }
    return List.copyOf(distinct);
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
              + UriUtils.encodePathSegment(
                  TheNulReplaysOfARequest.withANulInside(UriUtils.decode(segment, UTF_8)), UTF_8)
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
      if (!theStatusesNulReplaysOf.containsKey(module.id())) {
        unswept.add(module.id());
      }
    }
    return List.copyOf(unswept);
  }

  private int theReplaysTheRecordingCallsFor() {
    int replays = 0;
    for (ARecordedWireRequest request : recorded) {
      replays++;
      replays += theBasicCredentialsIn(request.header("authorization"));
      String query = request.query();
      if (query != null) {
        replays += theNamesAndValuesIn(query);
      }
      String body = request.body();
      if (body != null && TheNulReplaysOfARequest.isAForm(request)) {
        replays += theNamesAndValuesIn(body);
      }
      if (body != null && TheNulReplaysOfARequest.isJson(request)) {
        replays += theKeysAndStringsIn(json.readTree(body));
      }
    }
    return replays;
  }

  private static int theBasicCredentialsIn(@Nullable String authorization) {
    if (authorization == null
        || !authorization.regionMatches(true, 0, "Basic ", 0, "Basic ".length())) {
      return 0;
    }
    byte[] decoded;
    try {
      decoded = Base64.getMimeDecoder().decode(authorization.substring("Basic ".length()));
    } catch (IllegalArgumentException notBase64) {
      return 0;
    }
    return new String(decoded, UTF_8).contains(":") ? 2 : 1;
  }

  private static int theNamesAndValuesIn(String pairs) {
    MultiValueMap<String, String> parameters =
        UriComponentsBuilder.newInstance().query(pairs).build().getQueryParams();
    int namesAndValues = 0;
    for (List<String> named : parameters.values()) {
      for (String value : named) {
        namesAndValues += value == null ? 1 : 2;
      }
    }
    return namesAndValues;
  }

  private static int theKeysAndStringsIn(JsonNode node) {
    if (node.isString()) {
      return 1;
    }
    int keysAndStrings = node.isObject() ? node.size() : 0;
    for (JsonNode inside : node.values()) {
      keysAndStrings += theKeysAndStringsIn(inside);
    }
    return keysAndStrings;
  }

  private int theSegmentsOfEveryDistinctRecordedRoute() {
    Set<String> routes = new LinkedHashSet<>();
    for (ARecordedWireRequest request : recorded) {
      routes.add(request.method() + " " + request.route());
    }
    int segments = 0;
    for (String route : routes) {
      for (String segment : route.substring(route.indexOf(' ') + 1).split("/", -1)) {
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
    for (String accountId : configurations.identitiesOf(module, SmokeNamespace.RUN)) {
      configurations.remove(module, SmokeNamespace.RUN, accountId);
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
