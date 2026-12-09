package dev.marcinromanowski.pspsim.provider.autra;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.audit.AuditTrail;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.DeliveryShaping;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.OutsideAnyUnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.AttemptRendering;
import dev.marcinromanowski.pspsim.kernel.webhook.InMemoryWebhookDeliveries;
import dev.marcinromanowski.pspsim.kernel.webhook.MerchantResponse;
import dev.marcinromanowski.pspsim.kernel.webhook.RetryPlan;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDelivery;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDeliveryRequest;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingSecrets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AutraWebhookSigningTest {
  private static final TestRunId RUN = TestRunId.of("autra-signing");
  private static final TestRunId OTHER = TestRunId.of("autra-signing-other");
  private static final String ACCOUNT = "merchant";
  private static final String SEED = "s".repeat(32);
  private static final String ROTATED = "r".repeat(32);
  private static final String SEED_SIGNATURE =
      "sha256=aafcd736fad4fd570e4f64c8812f10e3791cbdb81fdbbae78c0adc69ff82289e";
  private static final String ROTATED_SIGNATURE =
      "sha256=786310e4be3a5dcff0a875fcd099e740f8bf019f7c73d23916c5f4cb7ae3ccd5";
  private static final Instant NOW = Instant.parse("2026-12-03T11:00:00Z");
  private static final byte[] BODY =
      "{ \"eventId\": \"fixed-event\", \"amount\": 1.00 }".getBytes(UTF_8);
  private final AutraDoubles.Merchants merchants = new AutraDoubles.Merchants();
  private final StoredSecrets secrets = new StoredSecrets();
  private final IdGenerator ids = new AutraDoubles.CountingIds();
  private final AutraWebhookSigning signing = new AutraWebhookSigning(merchants, secrets, ids);

  @Test
  void omitted_secret_inherits_generates_and_reuses_without_crossing_account_or_run() {
    merchant(RUN, ACCOUNT, Map.of("webhookSecret", SEED));
    merchant(OTHER, ACCOUNT, Map.of());
    merchant(RUN, "second", Map.of());
    assertThat(signing.reuseOrReplace(RUN, ACCOUNT, null)).isEqualTo(SEED);
    assertThat(signing.hasRuntime(RUN, ACCOUNT)).isTrue();
    assertThat(signing.reuseOrReplace(RUN, ACCOUNT, ROTATED)).isEqualTo(ROTATED);
    assertThat(signing.reuseOrReplace(RUN, ACCOUNT, null)).isEqualTo(ROTATED);
    String generated = signing.reuseOrReplace(OTHER, ACCOUNT, null);
    assertThat(generated).matches("[0-9a-f]{64}");
    assertThat(signing.reuseOrReplace(OTHER, ACCOUNT, null)).isEqualTo(generated);
    assertThat(signing.reuseOrReplace(RUN, "second", null)).isNotEqualTo(generated);
    signing.clear(RUN);
    assertThat(signing.hasRuntime(RUN, ACCOUNT)).isFalse();
    assertThat(signing.hasRuntime(OTHER, ACCOUNT)).isTrue();
    assertThat(signing.reuseOrReplace(RUN, ACCOUNT, null)).isEqualTo(SEED);
    signing.clearAll();
    assertThat(signing.hasRuntime(OTHER, ACCOUNT)).isFalse();
  }

  @Test
  void the_active_secret_is_named_by_where_it_came_from_and_never_by_its_value() {
    merchant(RUN, ACCOUNT, Map.of("webhookSecret", SEED));
    merchant(RUN, "unsigned", Map.of());
    assertThat(signing.theActiveSecret(RUN, ACCOUNT))
        .isEqualTo(PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET);
    assertThat(signing.theActiveSecret(RUN, "unsigned")).isEqualTo(PixBankingSecrets.Active.NONE);
    assertThat(signing.theActiveSecret(RUN, "nobody")).isEqualTo(PixBankingSecrets.Active.NONE);
    signing.reuseOrReplace(RUN, ACCOUNT, null);
    assertThat(signing.theActiveSecret(RUN, ACCOUNT))
        .as("a subscription that left secret out reuses the configured one")
        .isEqualTo(PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET);
    signing.reuseOrReplace(RUN, ACCOUNT, ROTATED);
    assertThat(signing.theActiveSecret(RUN, ACCOUNT))
        .isEqualTo(PixBankingSecrets.Active.ONE_A_SUBSCRIPTION_SET);
    signing.reuseOrReplace(RUN, "unsigned", null);
    assertThat(signing.theActiveSecret(RUN, "unsigned"))
        .as("a secret a subscription generated is one a subscription set")
        .isEqualTo(PixBankingSecrets.Active.ONE_A_SUBSCRIPTION_SET);
  }

  @Test
  void every_attempt_uses_current_secret_and_keeps_raw_bytes_event_target_and_attempt_history() {
    merchant(RUN, ACCOUNT, Map.of("webhookSecret", SEED));
    List<WebhookPayload> sent = new ArrayList<>();
    WebhookDispatcher dispatcher =
        new WebhookDispatcher(
            new InMemoryWebhookDeliveries(),
            (url, payload) -> {
              assertThat(url).isEqualTo("https://merchant.example/callback");
              sent.add(payload);
              return new MerchantResponse.Answered(503, "retry");
            },
            mock(AuditTrail.class),
            AutraDoubles.clockAt(NOW),
            ids,
            new RetryPlan(List.of(Duration.ZERO, Duration.ZERO)),
            new DeliveryShaping(new InMemoryScenarioRules()),
            List.of(new AutraCallbackAcknowledgement()),
            List.of(signing),
            OutsideAnyUnitOfWork.RUNS_AT_ONCE);
    WebhookPayload payload = payload();
    WebhookDelivery delivery =
        dispatcher
            .schedule(
                new WebhookDeliveryRequest(
                    AutraIdentity.AUTRA,
                    RUN,
                    ACCOUNT,
                    "acquiring.financial_transaction",
                    "pix",
                    "https://merchant.example/callback",
                    payload,
                    "fixed-event",
                    null,
                    Duration.ofSeconds(1)))
            .getFirst();
    signing.reuseOrReplace(RUN, ACCOUNT, ROTATED);
    dispatcher.retry(AutraIdentity.AUTRA, RUN, delivery.deliveryId());
    signing.reuseOrReplace(RUN, ACCOUNT, SEED);
    assertThat(dispatcher.deliverDue(AutraIdentity.AUTRA, RUN)).isEqualTo(1);
    signing.reuseOrReplace(RUN, ACCOUNT, ROTATED);
    dispatcher.retry(AutraIdentity.AUTRA, RUN, delivery.deliveryId());
    assertThat(sent).hasSize(3);
    assertThat(sent)
        .allSatisfy(
            attempt -> {
              assertThat(attempt.body()).containsExactly(BODY);
              assertThat(attempt.sanitizedBody()).isEqualTo(payload.sanitizedBody());
              assertThat(attempt.providerHeaders())
                  .containsEntry("User-Agent", List.of("Autra-Webhooks/1.0"));
              assertThat(attempt.providerHeaders())
                  .containsOnlyKeys("User-Agent", AutraWebhookSigning.SIGNATURE);
            });
    List<String> expected = List.of(ROTATED_SIGNATURE, SEED_SIGNATURE, ROTATED_SIGNATURE);
    assertThat(sent)
        .extracting(
            attempt -> attempt.providerHeaders().get(AutraWebhookSigning.SIGNATURE).getFirst())
        .containsExactlyElementsOf(expected);
    assertThat(dispatcher.attemptsOf(delivery.deliveryId()))
        .extracting(
            attempt ->
                java.util.Objects.requireNonNull(attempt.sentHeaders())
                    .get(AutraWebhookSigning.SIGNATURE)
                    .getFirst())
        .containsExactlyElementsOf(expected);
    WebhookDelivery stored =
        dispatcher.find(AutraIdentity.AUTRA, RUN, delivery.deliveryId()).orElseThrow();
    assertThat(stored.eventId()).isEqualTo("fixed-event");
    assertThat(stored.payload()).isEqualTo(payload);
    assertThat(signing.provider()).isEqualTo(AutraIdentity.AUTRA);
  }

  @Test
  void configured_seed_signs_without_runtime_and_missing_secret_removes_stale_signatures() {
    merchant(RUN, ACCOUNT, Map.of("webhookSecret", SEED));
    WebhookDelivery delivery = mock(WebhookDelivery.class);
    when(delivery.testRunId()).thenReturn(RUN);
    when(delivery.merchantId()).thenReturn(ACCOUNT);
    when(delivery.payload()).thenReturn(payload());
    assertThat(
            ((AttemptRendering.Rendering.Sending) signing.renderFor(delivery, "unused", NOW))
                .payload()
                .providerHeaders())
        .containsEntry(AutraWebhookSigning.SIGNATURE, List.of(SEED_SIGNATURE));
    merchant(RUN, ACCOUNT, Map.of());
    assertThat(
            ((AttemptRendering.Rendering.Sending) signing.renderFor(delivery, "unused", NOW))
                .payload()
                .providerHeaders())
        .containsOnlyKeys("User-Agent");
    merchants.remove(RUN, ACCOUNT);
    assertThat(signing.renderFor(delivery, "unused", NOW))
        .isInstanceOf(AttemptRendering.Rendering.NothingThisProviderWouldSend.class);
    assertThatThrownBy(() -> signing.reuseOrReplace(RUN, ACCOUNT, null))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void keeping_the_active_secret_keeps_the_one_a_subscription_set_over_the_configured_one() {
    merchant(RUN, ACCOUNT, Map.of("webhookSecret", SEED));
    signing.reuseOrReplace(RUN, ACCOUNT, ROTATED);

    assertThat(signing.keepTheActive(RUN, ACCOUNT)).isTrue();

    assertThat(secrets.find(RUN, ACCOUNT)).contains(ROTATED);
    assertThat(signing.theActiveSecret(RUN, ACCOUNT))
        .isEqualTo(PixBankingSecrets.Active.ONE_A_SUBSCRIPTION_SET);
  }

  @Test
  void keeping_the_active_secret_keeps_the_configured_one_as_a_put_leaving_secret_out_does() {
    merchant(RUN, ACCOUNT, Map.of("webhookSecret", SEED));

    assertThat(signing.keepTheActive(RUN, ACCOUNT)).isTrue();

    assertThat(secrets.find(RUN, ACCOUNT)).contains(SEED);
    assertThat(signing.theActiveSecret(RUN, ACCOUNT))
        .isEqualTo(PixBankingSecrets.Active.THE_CONFIGURED_WEBHOOK_SECRET);
  }

  @Test
  void keeping_the_active_secret_where_none_is_active_generates_nothing_and_stores_nothing() {
    merchant(RUN, ACCOUNT, Map.of());

    assertThat(signing.keepTheActive(RUN, ACCOUNT)).isFalse();

    assertThat(signing.hasRuntime(RUN, ACCOUNT)).isFalse();
    assertThat(signing.theActiveSecret(RUN, ACCOUNT)).isEqualTo(PixBankingSecrets.Active.NONE);
    assertThatThrownBy(() -> signing.keepTheActive(RUN, "nobody"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("A subscription requires a configured Autra account.");
  }

  private void merchant(TestRunId run, String account, Map<String, String> settings) {
    merchants.merge(run, List.of(AutraDoubles.merchant(run, account, "123", settings)));
  }

  private static WebhookPayload payload() {
    return new WebhookPayload(
        "application/json",
        Map.of("User-Agent", List.of("Autra-Webhooks/1.0"), "x-autra-signature", List.of("stale")),
        BODY,
        Map.of("eventId", List.of("fixed-event")));
  }

  private static final class StoredSecrets implements AutraWebhookSecrets {
    private final Map<TestRunId, Map<String, String>> stored = new LinkedHashMap<>();

    @Override
    public Optional<String> find(TestRunId run, String account) {
      return Optional.ofNullable(stored.getOrDefault(run, Map.of()).get(account));
    }

    @Override
    public void save(TestRunId run, String account, String value) {
      stored.computeIfAbsent(run, _ -> new LinkedHashMap<>()).put(account, value);
    }

    @Override
    public int clear(TestRunId run) {
      Map<String, String> removed = stored.remove(run);
      return removed == null ? 0 : removed.size();
    }

    @Override
    public int clearAll() {
      int count = stored.values().stream().mapToInt(Map::size).sum();
      stored.clear();
      return count;
    }
  }
}
