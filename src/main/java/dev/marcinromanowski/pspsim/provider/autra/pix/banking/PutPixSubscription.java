package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraBody;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIdentifiers;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraOperationResult;
import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class PutPixSubscription {
  private static final Set<String> FIELDS =
      Set.of("url", "secret", "eventTypes", "enabled", "auth");
  private static final Set<String> EVENTS =
      Set.of(
          "*",
          "pix_payment.completed",
          "pix_payment.failed",
          "pix_payment.rejected",
          "pix_payment.error",
          "pix_payment.received",
          PixReversalCompletedEvent.TYPE,
          PixBankingAccounts.Account.A_RETURN_CREDITED);
  private final PixSubscriptions subscriptions;
  private final PixBankingSecrets secrets;
  private final IdGenerator ids;

  PutPixSubscription(PixSubscriptions subscriptions, PixBankingSecrets secrets, IdGenerator ids) {
    this.subscriptions = subscriptions;
    this.secrets = secrets;
    this.ids = ids;
  }

  AutraOperationResult handle(
      AutraApiCall call, PixBankingAccounts.Account account, AutraCallContext context) {
    Optional<AutraJson.JsonObject> parsed = call.body();
    if (parsed.isEmpty()) {
      return BankingAnswers.badRequest("A subscription requires a JSON object.");
    }
    AutraJson.JsonObject body = parsed.get();
    AutraOperationResult refusal = refusalOf(body, account);
    if (refusal != null) {
      return refusal;
    }
    PixSubscription subscription = subscriptionOf(body, account, context);
    String secret =
        secrets.reuseOrReplace(
            context.testRunId(), context.accountId(), body.text("secret").orElse(null));
    subscriptions.save(context.testRunId(), context.accountId(), subscription);
    return AutraOperationResult.succeeded(null, AutraBody.of(200, subscription.json(secret)));
  }

  Optional<String> keepingTheActiveSecret(
      AutraJson.JsonObject body, PixBankingAccounts.Account account, AutraCallContext context) {
    AutraOperationResult refusal = refusalOf(body, account);
    if (refusal != null) {
      return Optional.of(BankingAnswers.inItsOwnWords(refusal));
    }
    if (!secrets.keepTheActive(context.testRunId(), context.accountId())) {
      return Optional.of(PixBankingSetupSteps.NO_SECRET_IS_ACTIVE);
    }
    subscriptions.save(
        context.testRunId(), context.accountId(), subscriptionOf(body, account, context));
    return Optional.empty();
  }

  private PixSubscription subscriptionOf(
      AutraJson.JsonObject body, PixBankingAccounts.Account account, AutraCallContext context) {
    Instant now = context.now().truncatedTo(ChronoUnit.MICROS);
    Optional<PixSubscription> existing =
        subscriptions.find(context.testRunId(), context.accountId());
    return new PixSubscription(
        existing.map(PixSubscription::id).orElseGet(() -> AutraIdentifiers.uuidOf(ids)),
        account.tenantId(),
        body.text("url").orElseThrow(),
        eventTypes(body),
        body.member("enabled") instanceof AutraJson.JsonFlag flag ? flag.value() : true,
        existing.map(PixSubscription::createdAt).orElse(now),
        now);
  }

  private static @Nullable AutraOperationResult refusalOf(
      AutraJson.JsonObject body, PixBankingAccounts.Account account) {
    if (!FIELDS.containsAll(body.members().keySet())) {
      return BankingAnswers.badRequest("Unsupported subscription field.");
    }
    if (body.text("url").filter(PutPixSubscription::isAWebUrl).isEmpty()) {
      return BankingAnswers.refusedSetup("INVALID_URL", "A valid HTTP or HTTPS URL is required.");
    }
    if (body.has("secret")) {
      Optional<String> secret = body.text("secret").filter(ANulCharacter::isAbsentFrom);
      if (secret.isEmpty()) {
        return BankingAnswers.badRequest("secret must be a string without NUL characters.");
      }
      String value = secret.get();
      if (value.codePointCount(0, value.length()) < 32) {
        return BankingAnswers.refusedSetup(
            "SECRET_TOO_SHORT", "secret must contain at least 32 characters.");
      }
    }
    if (body.has("eventTypes")
        && (!(body.member("eventTypes") instanceof AutraJson.JsonArray array)
            || !array.elements().stream()
                .allMatch(
                    element ->
                        element instanceof AutraJson.JsonText text
                            && EVENTS.contains(text.value())))) {
      return BankingAnswers.refusedSetup(
          "INVALID_EVENT_TYPE", "Unsupported pix-payments event type.");
    }
    Optional<String> notYetAFilter =
        eventTypes(body).stream().filter(type -> !account.admitsAFilterNaming(type)).findFirst();
    if (notYetAFilter.isPresent()) {
      return BankingAnswers.refusedSetup("INVALID_EVENT_TYPE", notYetAFilter(notYetAFilter.get()));
    }
    if (body.has("enabled") && !(body.member("enabled") instanceof AutraJson.JsonFlag)) {
      return BankingAnswers.badRequest("enabled must be a boolean.");
    }
    if (body.has("auth")
        && body.object("auth")
            .filter(
                auth ->
                    auth.members().keySet().equals(Set.of("type"))
                        && auth.text("type").filter("NONE"::equals).isPresent())
            .isEmpty()) {
      return BankingAnswers.refusedSetup(
          "UNSUPPORTED_AUTH", "This simulator supports only auth NONE.");
    }
    return null;
  }

  static String notYetAFilter(String eventType) {
    return eventType + " cannot be subscribed to by name yet. Subscribe with * to receive it.";
  }

  private static boolean isAWebUrl(String value) {
    try {
      URI uri = URI.create(value);
      return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
          && uri.getHost() != null
          && uri.getUserInfo() == null;
    } catch (IllegalArgumentException invalid) {
      return false;
    }
  }

  private static List<String> eventTypes(AutraJson.JsonObject body) {
    return body.member("eventTypes") instanceof AutraJson.JsonArray array
        ? array.elements().stream().map(element -> ((AutraJson.JsonText) element).value()).toList()
        : List.of("*");
  }
}
