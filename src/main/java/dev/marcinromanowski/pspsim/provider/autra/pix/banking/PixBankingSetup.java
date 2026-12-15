package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.spi.AValueAFieldOffers;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.SetupFact;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.SetupRow;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.SetupStep;
import dev.marcinromanowski.pspsim.kernel.spi.AccountSetup.StepState;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class PixBankingSetup {
  static final String KEY = "pix-key";
  static final String WEBHOOK = "pix-webhook";
  private static final String KEY_STEP = "Step 1. Make sure your account has an active Pix key";
  private static final String SUBSCRIPTION_STEP = "Step 2. Subscribe to the Pix webhook";

  private PixBankingSetup() {}

  static final String NOT_CONFIGURED =
      "Pix Banking is not configured on this account. It names no bankingAccountUuid and"
          + " tenantId, so there is no Pix key or webhook subscription to set up.";

  static AccountSetup notConfigured(String accountId) {
    return new AccountSetup(accountId, NOT_CONFIGURED, List.of());
  }

  static AccountSetup of(
      String accountId,
      PixBankingAccounts.Account account,
      List<PixKey> keys,
      @Nullable PixSubscription subscription,
      PixBankingSecrets.Active secret) {
    return new AccountSetup(
        accountId,
        "Steps 1 and 2 of Autra's Pix Banking guide for Banking account "
            + account.accountUuid()
            + ", each done once, through Autra's Banking API or as a setup step this simulator"
            + " performs.",
        List.of(keyStep(account, keys), subscriptionStep(account, subscription, secret)));
  }

  static List<AValueAFieldOffers> theActiveKeys(List<PixKey> keys) {
    List<AValueAFieldOffers> offered = new ArrayList<>();
    for (PixKey key : keys) {
      offered.add(
          new AValueAFieldOffers(
              key.value(),
              "ACTIVE EVP key of " + key.accountUuid() + ", created " + key.createdAt()));
    }
    return List.copyOf(offered);
  }

  private static SetupStep keyStep(PixBankingAccounts.Account account, List<PixKey> keys) {
    if (keys.isEmpty()) {
      return new SetupStep(
          KEY,
          KEY_STEP,
          StepState.TO_DO,
          "The account has no ACTIVE key. POST /v1/banking/accounts/"
              + account.accountUuid()
              + "/pix-keys with {\"type\":\"EVP\"} creates one.",
          List.of());
    }
    List<SetupRow> rows = new ArrayList<>();
    for (PixKey key : keys) {
      rows.add(
          new SetupRow(
              List.of(
                  new SetupFact("value", key.value()),
                  new SetupFact("type", "EVP"),
                  new SetupFact("status", "ACTIVE"),
                  new SetupFact("createdAt", key.createdAt().toString()))));
    }
    return new SetupStep(
        KEY,
        KEY_STEP,
        StepState.DONE,
        "The account has an ACTIVE EVP key. A charge sends its value as pixKey.",
        rows);
  }

  private static SetupStep subscriptionStep(
      PixBankingAccounts.Account account,
      @Nullable PixSubscription subscription,
      PixBankingSecrets.Active secret) {
    if (subscription == null) {
      return new SetupStep(
          WEBHOOK,
          SUBSCRIPTION_STEP,
          StepState.TO_DO,
          "Not subscribed, so a received payment is delivered nowhere. PUT"
              + " /v1/banking/webhooks/pix-payments subscribes. A PUT that leaves secret out signs"
              + " with "
              + whatAPutLeavingSecretOutSignsWith(secret)
              + ".",
          List.of());
    }
    SetupRow row =
        new SetupRow(
            List.of(
                new SetupFact("url", subscription.url()),
                new SetupFact("eventTypes", String.join(", ", subscription.eventTypes())),
                new SetupFact("enabled", String.valueOf(subscription.enabled())),
                new SetupFact("createdAt", subscription.createdAt().toString()),
                new SetupFact("updatedAt", subscription.updatedAt().toString()),
                new SetupFact("signing secret", theSigningSecret(secret))));
    if (subscription.delivers(PixReceivedEvent.TYPE, account)) {
      return new SetupStep(
          WEBHOOK,
          SUBSCRIPTION_STEP,
          StepState.DONE,
          "Subscribed. A received payment is delivered to the url below.",
          List.of(row));
    }
    return new SetupStep(
        WEBHOOK,
        SUBSCRIPTION_STEP,
        StepState.TO_DO,
        subscription.enabled()
            ? "Subscribed to eventTypes that leave out pix_payment.received, so a received payment"
                + " is delivered nowhere. A PUT with eventTypes [\"*\"] includes it."
            : "Subscribed but disabled, so a received payment is delivered nowhere. A PUT with"
                + " enabled true turns it on.",
        List.of(row));
  }

  private static String whatAPutLeavingSecretOutSignsWith(PixBankingSecrets.Active secret) {
    return switch (secret) {
      case THE_CONFIGURED_WEBHOOK_SECRET -> "the configured webhookSecret";
      case ONE_A_SUBSCRIPTION_SET -> "the secret a subscription set";
      case NONE -> "a secret it generates and answers once";
    };
  }

  private static String theSigningSecret(PixBankingSecrets.Active secret) {
    return switch (secret) {
      case THE_CONFIGURED_WEBHOOK_SECRET -> "active, the configured webhookSecret";
      case ONE_A_SUBSCRIPTION_SET -> "active, set by a subscription PUT";
      case NONE -> "none, deliveries are unsigned";
    };
  }
}
