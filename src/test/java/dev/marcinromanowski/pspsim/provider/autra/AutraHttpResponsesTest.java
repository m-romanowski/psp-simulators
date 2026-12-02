package dev.marcinromanowski.pspsim.provider.autra;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.audit.ProviderOutcome;
import dev.marcinromanowski.pspsim.kernel.fault.FaultDelayCeiling;
import dev.marcinromanowski.pspsim.kernel.fault.FaultedDelivery;
import dev.marcinromanowski.pspsim.kernel.fault.RenderedResponse;
import dev.marcinromanowski.pspsim.kernel.fault.ScheduledDeliveries;
import dev.marcinromanowski.pspsim.kernel.fault.TransportFault;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiResponse;
import jakarta.servlet.AsyncEvent;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.context.request.async.StandardServletAsyncWebRequest;
import org.springframework.web.context.request.async.WebAsyncManager;
import org.springframework.web.context.request.async.WebAsyncUtils;

class AutraHttpResponsesTest {

  private static final TestRunId RUN = TestRunId.of("autra-http-responses");
  private static final Duration DELAY = Duration.ofMillis(400);
  private static final FaultDelayCeiling CEILING = new FaultDelayCeiling(Duration.ofSeconds(9));

  private final List<Duration> delays = new ArrayList<>();
  private final List<Runnable> scheduled = new ArrayList<>();
  private final ScheduledDeliveries deliveries =
      new ScheduledDeliveries(
          (delay, delivery) -> {
            delays.add(delay);
            scheduled.add(delivery);
            return () -> {};
          });
  private final AutraHttpResponses responses = new AutraHttpResponses(deliveries, CEILING);

  @Test
  void an_immediate_answer_preserves_its_status_media_type_bytes_and_faulted_content_length() {
    FaultedDelivery truncated = new TransportFault.TruncatedBody().applyTo(rendered());

    ResponseEntity<?> written = (ResponseEntity<?>) responses.delivered(response(truncated));

    assertThat(written.getStatusCode().value()).isEqualTo(truncated.httpStatus());
    assertThat(written.getHeaders().getFirst("Content-Type")).isEqualTo(truncated.contentType());
    assertThat(written.getHeaders().getContentLength())
        .isEqualTo(truncated.declaredContentLength());
    assertThat(written.getBody()).isEqualTo(truncated.body());
    assertThat(scheduled).isEmpty();
  }

  @Test
  void an_answer_declaring_no_body_is_written_without_one() {
    ResponseEntity<?> written =
        (ResponseEntity<?>)
            responses.delivered(
                response(new RenderedResponse(204, "application/json", new byte[0]).asDelivered()));

    assertThat(written.getStatusCode().value()).isEqualTo(204);
    assertThat(written.getBody()).isNull();
    assertThat(scheduled).isEmpty();
  }

  @Test
  void a_delayed_answer_keeps_its_bytes_until_the_scheduled_delivery_runs() {
    DeferredResult<?> held = held();

    assertThat(held.hasResult()).isFalse();
    assertThat(delays).containsExactly(DELAY);
    scheduled.getFirst().run();

    ResponseEntity<?> written = (ResponseEntity<?>) held.getResult();
    assertThat(written.getStatusCode().value()).isEqualTo(201);
    assertThat(written.getHeaders().getFirst("Content-Type")).isEqualTo("application/json");
    assertThat(written.getBody()).isEqualTo(rendered().body());
    assertThat(deliveries.cancel(AutraIdentity.AUTRA, RUN)).isZero();
  }

  @Test
  void a_reset_replaces_a_held_answer_with_a_diagnostic_and_never_delivers_its_stale_bytes() {
    DeferredResult<?> held = held();

    assertThat(deliveries.cancel(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
    scheduled.getFirst().run();

    assertDiagnostic(held, 503, "was reset before the delay elapsed");
  }

  @Test
  void shutdown_replaces_a_held_answer_with_a_diagnostic() {
    DeferredResult<?> held = held();

    deliveries.close();
    scheduled.getFirst().run();

    assertDiagnostic(held, 503, "shut down before the delay elapsed");
  }

  @Test
  void a_container_timeout_answers_504_and_prevents_later_delivery() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    StandardServletAsyncWebRequest async = asyncOf(request);
    DeferredResult<?> held = heldWhile(request, async);

    assertThat(request.getAsyncContext().getTimeout())
        .isEqualTo(CEILING.deliveryDeadline().toMillis());
    async.onTimeout(new AsyncEvent(request.getAsyncContext()));
    scheduled.getFirst().run();

    assertDiagnostic(held, 504, "did not deliver it before the asynchronous request deadline");
    assertThat(deliveries.cancel(AutraIdentity.AUTRA, RUN)).isZero();
  }

  @Test
  void a_connection_error_settles_the_delivery_without_writing_the_original_answer()
      throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    StandardServletAsyncWebRequest async = asyncOf(request);
    DeferredResult<?> held = heldWhile(request, async);
    IllegalStateException disconnected = new IllegalStateException("connection closed");

    async.onError(new AsyncEvent(request.getAsyncContext(), disconnected));
    assertThat(deliveries.cancel(AutraIdentity.AUTRA, RUN)).isZero();
    scheduled.getFirst().run();

    assertThat(held.getResult()).isSameAs(disconnected);
  }

  private DeferredResult<?> held() {
    return (DeferredResult<?>)
        responses.delivered(
            response(new TransportFault.DelayedResponse(DELAY).applyTo(rendered())));
  }

  private DeferredResult<?> heldWhile(
      MockHttpServletRequest request, StandardServletAsyncWebRequest async) throws Exception {
    DeferredResult<?> held = held();
    WebAsyncManager manager = WebAsyncUtils.getAsyncManager(request);
    manager.setAsyncWebRequest(async);
    manager.startDeferredResultProcessing(held);
    return held;
  }

  private static StandardServletAsyncWebRequest asyncOf(MockHttpServletRequest request) {
    request.setAsyncSupported(true);
    return new StandardServletAsyncWebRequest(request, new MockHttpServletResponse());
  }

  private static void assertDiagnostic(DeferredResult<?> held, int status, String explanation) {
    ResponseEntity<?> answer = (ResponseEntity<?>) held.getResult();
    byte[] body = (byte[]) answer.getBody();
    assertThat(answer.getStatusCode().value()).isEqualTo(status);
    assertThat(answer.getHeaders().getFirst("Content-Type")).isEqualTo("text/plain; charset=utf-8");
    assertThat(answer.getHeaders().getContentLength()).isEqualTo(body.length);
    assertThat(new String(body, StandardCharsets.UTF_8)).contains(explanation);
  }

  private static RenderedResponse rendered() {
    return new RenderedResponse(
        201, "application/json", "{\"status\":\"accepted\"}".getBytes(StandardCharsets.UTF_8));
  }

  private static AutraApiResponse response(FaultedDelivery delivered) {
    return new AutraApiResponse(RUN, delivered, ProviderOutcome.SUCCESS, null);
  }
}
