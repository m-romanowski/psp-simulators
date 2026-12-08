package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.webhook.AttemptRendering;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDelivery;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookPayload;
import dev.marcinromanowski.pspsim.provider.autra.pix.banking.PixBankingSecrets;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class AutraWebhookSigning implements AttemptRendering, PixBankingSecrets {
  static final String SIGNATURE = "X-Autra-Signature";
  private final AutraMerchants merchants;
  private final AutraWebhookSecrets secrets;
  private final IdGenerator ids;

  AutraWebhookSigning(AutraMerchants merchants, AutraWebhookSecrets secrets, IdGenerator ids) {
    this.merchants = merchants;
    this.secrets = secrets;
    this.ids = ids;
  }

  @Override
  public ProviderId provider() {
    return AutraIdentity.AUTRA;
  }

  @Override
  public Rendering renderFor(WebhookDelivery delivery, String targetUrl, Instant attemptedAt) {
    Optional<AutraMerchant> merchant = merchants.find(delivery.testRunId(), delivery.merchantId());
    if (merchant.isEmpty()) {
      return new Rendering.NothingThisProviderWouldSend(
          "The Autra account of this webhook is no longer configured in this test run.");
    }
    WebhookPayload payload = delivery.payload();
    byte[] body = payload.body();
    Map<String, List<String>> headers = new LinkedHashMap<>(payload.providerHeaders());
    headers.keySet().removeIf(SIGNATURE::equalsIgnoreCase);
    String secret = currentSecret(merchant.get());
    if (secret != null) {
      headers.put(SIGNATURE, List.of(AutraWebhookSecret.signatureOf(secret, body)));
    }
    return new Rendering.Sending(
        new WebhookPayload(payload.contentType(), headers, body, payload.sanitizedBody()));
  }

  @Override
  public String reuseOrReplace(TestRunId run, String accountId, @Nullable String proposed) {
    String value = proposed == null ? currentSecret(configured(run, accountId)) : proposed;
    if (value == null) {
      value = ids.hex(64);
    }
    secrets.save(run, accountId, value);
    return value;
  }

  @Override
  public boolean keepTheActive(TestRunId run, String accountId) {
    String active = currentSecret(configured(run, accountId));
    if (active == null) {
      return false;
    }
    secrets.save(run, accountId, active);
    return true;
  }

  @Override
  public Active theActiveSecret(TestRunId run, String accountId) {
    Optional<AutraMerchant> merchant = merchants.find(run, accountId);
    if (merchant.isEmpty()) {
      return Active.NONE;
    }
    String configured = merchant.get().webhookSecret();
    Optional<String> set = secrets.find(run, accountId);
    if (set.isPresent() && !set.get().equals(configured)) {
      return Active.ONE_A_SUBSCRIPTION_SET;
    }
    return configured == null ? Active.NONE : Active.THE_CONFIGURED_WEBHOOK_SECRET;
  }

  private AutraMerchant configured(TestRunId run, String accountId) {
    return merchants
        .find(run, accountId)
        .orElseThrow(
            () -> new IllegalStateException("A subscription requires a configured Autra account."));
  }

  private @Nullable String currentSecret(AutraMerchant merchant) {
    return secrets
        .find(merchant.testRunId(), merchant.accountId())
        .orElse(merchant.webhookSecret());
  }

  boolean hasRuntime(TestRunId run, String accountId) {
    return secrets.find(run, accountId).isPresent();
  }

  void clear(TestRunId run) {
    secrets.clear(run);
  }

  void clearAll() {
    secrets.clearAll();
  }
}
