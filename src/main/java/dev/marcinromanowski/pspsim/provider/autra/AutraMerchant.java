package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.AShapeSaidInWords;
import dev.marcinromanowski.pspsim.kernel.credentials.Redaction;
import dev.marcinromanowski.pspsim.kernel.spi.ConfigurableField;
import dev.marcinromanowski.pspsim.kernel.spi.ConfiguredAccount;
import dev.marcinromanowski.pspsim.kernel.spi.DisclosedAccount;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderAccountFields;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderConfigurationRejectedException;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAcquiringAccount;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraAuthorizerMessage;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraMerchantNotFound;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraIncubatingFeature;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraWebhookSecret;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

record AutraMerchant(
    TestRunId testRunId,
    String accountId,
    String clientId,
    String clientSecret,
    String documentId,
    AutraOauthFailure oauthFailure,
    AutraOauthFieldCasing oauthFieldCasing,
    AutraRequestShape preAuthorizationShape,
    AutraRequestShape voidShape,
    String authorizerRejectedMessage,
    AutraMerchantNotFound merchantNotFoundStatus,
    AutraSaleDecline saleDecline,
    AutraAcquirerReport acquirerReport,
    @Nullable String webhookSecret,
    @Nullable AutraBankingIdentity banking,
    @Nullable String ownerId,
    Set<AutraIncubatingFeature> incubating) {

  AutraMerchant {
    incubating = Set.copyOf(incubating);
  }

  static final int LONGEST_DOCUMENT_THE_STORE_HOLDS = 32;

  static final String CLIENT_ID_PROPERTY = "clientId";

  static final String CLIENT_SECRET_PROPERTY = "clientSecret";

  static final String DOCUMENT_ID_PROPERTY = "documentId";

  static final String OWNER_ID_PROPERTY = "ownerId";

  static final String AN_OWNER_ID = "owner-0001";

  static final String DIGITS_ONLY_AS_WIDE_AS_THE_STORE_HOLDS =
      "[0-9]{1," + LONGEST_DOCUMENT_THE_STORE_HOLDS + "}";

  static final String A_DOCUMENT_AUTRA_PUBLISHES = "12345678000190";

  static final AShapeSaidInWords A_DOCUMENT =
      AShapeSaidInWords.of(DIGITS_ONLY_AS_WIDE_AS_THE_STORE_HOLDS, A_DOCUMENT_AUTRA_PUBLISHES);

  static final String A_CLIENT_ID_AUTRA_WOULD_TAKE = "autra-client-id";

  static final String A_CLIENT_SECRET_AUTRA_WOULD_TAKE = "autra-client-secret";

  static final ProviderAccountFields ACCOUNT_FIELDS =
      new ProviderAccountFields(
          AutraIdentity.AUTRA,
          List.of(
              new ConfigurableField(
                  CLIENT_ID_PROPERTY,
                  "client id",
                  "The first half of the Basic credential autra's token endpoint takes. The token"
                      + " endpoint reads the account out of that credential, and nothing else on"
                      + " the call names one. No two accounts of one test run may name the same"
                      + " one.",
                  true,
                  false,
                  List.of(),
                  A_CLIENT_ID_AUTRA_WOULD_TAKE),
              new ConfigurableField(
                  CLIENT_SECRET_PROPERTY,
                  "client secret",
                  "The second half of that Basic credential.",
                  true,
                  true,
                  List.of(),
                  A_CLIENT_SECRET_AUTRA_WOULD_TAKE),
              new ConfigurableField(
                  DOCUMENT_ID_PROPERTY,
                  "document id",
                  "The merchant's CPF or CNPJ, digits only, which every acquiring call of this"
                      + " contract carries and every Pix Banking reversal event sends as"
                      + " userDocument. No two accounts of one test run may name the same one.",
                  true,
                  false,
                  List.of(),
                  A_DOCUMENT_AUTRA_PUBLISHES),
              new ConfigurableField(
                  AutraBankingIdentity.ACCOUNT_UUID,
                  "Banking account UUID",
                  "The already opened Banking account, as a lowercase UUID. Configure it together"
                      + " with tenantId. This simulator supports one Banking account per configured"
                      + " Autra credential in a test run; no two accounts of that run may share it.",
                  false,
                  false,
                  List.of(),
                  AutraBankingIdentity.AN_ACCOUNT_UUID),
              new ConfigurableField(
                  AutraBankingIdentity.TENANT_ID,
                  "Banking tenant UUID",
                  "The tenant named in Banking events, as a lowercase UUID. Configure it together"
                      + " with bankingAccountUuid. This simulator models each configured Autra"
                      + " credential as a separate tenant within its test run.",
                  false,
                  false,
                  List.of(),
                  AutraBankingIdentity.A_TENANT_ID),
              new ConfigurableField(
                  OWNER_ID_PROPERTY,
                  "Banking owner id",
                  "The owner of the Banking account as Autra names it in ownerId of a Pix Banking"
                      + " reversal event, free text. Required with bankingAccountUuid and"
                      + " tenantId, and refused without them.",
                  false,
                  false,
                  List.of(),
                  AN_OWNER_ID),
              new ConfigurableField(
                  AutraOauthFailure.SETTING,
                  "how a refused credential reads",
                  "Which of the two answers autra publishes a refused credential with this account"
                      + " answers. Leaving it empty answers with autra's own default.",
                  false,
                  false,
                  AutraOauthFailure.acceptedValues()),
              new ConfigurableField(
                  AutraOauthFieldCasing.SETTING,
                  "how the token response is spelt",
                  "Which of the two spellings autra publishes the token response in this account"
                      + " answers. Leaving it empty answers with autra's own default.",
                  false,
                  false,
                  AutraOauthFieldCasing.acceptedValues()),
              new ConfigurableField(
                  AutraRequestShape.PRE_AUTHORIZATION_SETTING,
                  "which pre-authorization shape",
                  "Which of the two published pre-authorization request shapes this account"
                      + " enforces. Leaving it empty enforces autra's own default.",
                  false,
                  false,
                  AutraRequestShape.acceptedValues()),
              new ConfigurableField(
                  AutraRequestShape.VOID_SETTING,
                  "which void shape",
                  "Which of the two published void request shapes this account enforces. Leaving"
                      + " it empty enforces autra's own default.",
                  false,
                  false,
                  AutraRequestShape.acceptedValues()),
              new ConfigurableField(
                  AutraAuthorizerMessage.SETTING,
                  "the AUTHORIZER_REJECTED msg",
                  "Which msg accompanies an AUTHORIZER_REJECTED decline from this account, written"
                      + " as a two-digit issuer code, a space, a hyphen, a space and the text."
                      + " Leaving it empty sends autra's own default.",
                  false,
                  false,
                  List.of(),
                  AutraAuthorizerMessage.DEFAULT),
              new ConfigurableField(
                  AutraMerchantNotFound.SETTING,
                  "the MERCHANT_NOT_FOUND status",
                  "Which of the three statuses autra publishes MERCHANT_NOT_FOUND at this account"
                      + " answers with. Leaving it empty answers with autra's own default.",
                  false,
                  false,
                  AutraMerchantNotFound.acceptedValues()),
              new ConfigurableField(
                  AutraSaleDecline.SETTING,
                  "how a declined sale reads",
                  "Which of the two answers autra publishes a declined card sale with this account"
                      + " answers. Leaving it empty answers with autra's own default.",
                  false,
                  false,
                  AutraSaleDecline.acceptedValues()),
              new ConfigurableField(
                  AutraAcquirerReport.SETTING,
                  "whether the acquirer names it",
                  "Whether the acquirer names the transaction it took for this account. Autra"
                      + " publishes that name as trackingNumber, repeats it as nsu for"
                      + " compatibility, and publishes it as absent when the acquirer reports"
                      + " none. Leaving it empty names it.",
                  false,
                  false,
                  AutraAcquirerReport.acceptedValues()),
              new ConfigurableField(
                  AutraWebhookSecret.SETTING,
                  "webhook secret",
                  "The tenant callback secret every webhook of this account is signed with,"
                      + " acquiring and Pix Banking, "
                      + AutraWebhookSecret.SHORTEST_SECRET
                      + " characters or more. A Pix Banking subscription that sends its own secret"
                      + " replaces it until the test run is reset. Leaving it empty signs nothing"
                      + " until a Pix Banking subscription sets one.",
                  false,
                  true,
                  List.of(),
                  AutraWebhookSecret.A_SECRET_AUTRA_WOULD_TAKE),
              new ConfigurableField(
                  AutraIncubatingFeature.SETTING,
                  "incubating features",
                  "A comma-separated list of features Autra announced and has not confirmed live."
                      + " reversal-correlation adds reversalId and idempotencyKey to the"
                      + " operationData of pix_reversal.completed. reversal-event-filter lets a"
                      + " pix-payments subscription name pix_reversal.completed and"
                      + " pix_reversal.received, which this simulator never sends. Leaving it"
                      + " empty behaves as Autra describes its live service.",
                  false,
                  false,
                  List.of(),
                  AutraIncubatingFeature.BOTH_FEATURES_SEPARATED_THE_WAY_THIS_BOX_READS_THEM)));

  static final Set<String> CONFIGURATION_KEYS = Set.copyOf(ACCOUNT_FIELDS.keys());

  static final String CLIENT_ID_IS_THE_ACCOUNT =
      CLIENT_ID_PROPERTY
          + " is required by provider autra, because the token endpoint reads the account out of"
          + " the Basic credential and nothing else on that call names one";

  static final String CLIENT_SECRET_IS_REQUIRED =
      CLIENT_SECRET_PROPERTY
          + " is required by provider autra, because the published refusal \"invalid"
          + " clientSecret\" is the answer to a secret that does not match a stored one, and an"
          + " account with none could never produce it";

  static final String DOCUMENT_ID_IS_REQUIRED =
      DOCUMENT_ID_PROPERTY
          + " is required by provider autra, because it names the acquiring merchant and is the"
          + " userDocument Autra sends in every Pix Banking reversal event";

  static final String DOCUMENT_ID_IS_DIGITS_ONLY =
      A_DOCUMENT.theRefusalOf(DOCUMENT_ID_PROPERTY)
          + ". Provider autra publishes it as \"CPF ou CNPJ, sem mascara\", and a masked value"
          + " would be configured here and then match no request a client sends. The longest is"
          + " the simulator's own, because it keeps the merchant document of every payment and of"
          + " every order it claims in a column that wide, and a wider one accepted here would be"
          + " refused by that store on every request of the account: provider autra publishes no"
          + " length for this field at all";

  static final String OWNER_ID_NAMES_THE_BANKING_OWNER =
      OWNER_ID_PROPERTY
          + " names the owner of the Banking account, so it is configured only together with"
          + " bankingAccountUuid and tenantId";

  static final String OWNER_ID_IS_REQUIRED_WITH_BANKING =
      OWNER_ID_PROPERTY
          + " is required together with bankingAccountUuid and tenantId, because Autra sends it in"
          + " every Pix Banking reversal event";

  static final String INCUBATING_NAMES_BANKING_FEATURES =
      AutraIncubatingFeature.SETTING
          + " names features of a Banking account, so it is configured only together with"
          + " bankingAccountUuid and tenantId";

  static AutraMerchant of(String propertyPrefix, TestRunId testRunId, ConfiguredAccount account) {
    Map<String, String> configuration = account.configuration();
    String clientId =
        required(propertyPrefix, configuration, CLIENT_ID_PROPERTY, CLIENT_ID_IS_THE_ACCOUNT);
    String clientSecret =
        required(propertyPrefix, configuration, CLIENT_SECRET_PROPERTY, CLIENT_SECRET_IS_REQUIRED);
    AutraBankingIdentity banking = AutraBankingIdentity.of(propertyPrefix, configuration);
    String documentId =
        required(propertyPrefix, configuration, DOCUMENT_ID_PROPERTY, DOCUMENT_ID_IS_REQUIRED);
    if (!A_DOCUMENT.admits(documentId)) {
      throw new ProviderConfigurationRejectedException(propertyPrefix + DOCUMENT_ID_IS_DIGITS_ONLY);
    }
    return new AutraMerchant(
        testRunId,
        account.accountId(),
        clientId,
        clientSecret,
        documentId,
        refused(
            () ->
                AutraOauthFailure.of(
                    propertyPrefix + AutraOauthFailure.SETTING,
                    configuration.get(AutraOauthFailure.SETTING))),
        refused(
            () ->
                AutraOauthFieldCasing.of(
                    propertyPrefix + AutraOauthFieldCasing.SETTING,
                    configuration.get(AutraOauthFieldCasing.SETTING))),
        refused(
            () ->
                AutraRequestShape.of(
                    propertyPrefix + AutraRequestShape.PRE_AUTHORIZATION_SETTING,
                    configuration.get(AutraRequestShape.PRE_AUTHORIZATION_SETTING))),
        refused(
            () ->
                AutraRequestShape.of(
                    propertyPrefix + AutraRequestShape.VOID_SETTING,
                    configuration.get(AutraRequestShape.VOID_SETTING))),
        refused(
            () ->
                AutraAuthorizerMessage.of(
                    propertyPrefix + AutraAuthorizerMessage.SETTING,
                    configuration.get(AutraAuthorizerMessage.SETTING))),
        refused(
            () ->
                AutraMerchantNotFound.of(
                    propertyPrefix + AutraMerchantNotFound.SETTING,
                    configuration.get(AutraMerchantNotFound.SETTING))),
        refused(
            () ->
                AutraSaleDecline.of(
                    propertyPrefix + AutraSaleDecline.SETTING,
                    configuration.get(AutraSaleDecline.SETTING))),
        refused(
            () ->
                AutraAcquirerReport.of(
                    propertyPrefix + AutraAcquirerReport.SETTING,
                    configuration.get(AutraAcquirerReport.SETTING))),
        theSecretItSignsWith(propertyPrefix, configuration.get(AutraWebhookSecret.SETTING)),
        banking,
        theOwnerOf(propertyPrefix, banking, configuration.get(OWNER_ID_PROPERTY)),
        theFeaturesIncubatedBy(
            propertyPrefix, banking, configuration.get(AutraIncubatingFeature.SETTING)));
  }

  private static Set<AutraIncubatingFeature> theFeaturesIncubatedBy(
      String propertyPrefix, @Nullable AutraBankingIdentity banking, @Nullable String configured) {
    Set<AutraIncubatingFeature> features =
        refused(() -> AutraIncubatingFeature.of(propertyPrefix, configured));
    if (!features.isEmpty() && banking == null) {
      throw new ProviderConfigurationRejectedException(
          propertyPrefix + INCUBATING_NAMES_BANKING_FEATURES);
    }
    return features;
  }

  private static @Nullable String theOwnerOf(
      String propertyPrefix, @Nullable AutraBankingIdentity banking, @Nullable String configured) {
    String named = configured == null || configured.isBlank() ? null : configured.strip();
    if (banking == null && named != null) {
      throw new ProviderConfigurationRejectedException(
          propertyPrefix + OWNER_ID_NAMES_THE_BANKING_OWNER);
    }
    if (banking != null && named == null) {
      throw new ProviderConfigurationRejectedException(
          propertyPrefix + OWNER_ID_IS_REQUIRED_WITH_BANKING);
    }
    return named;
  }

  private static String required(
      String propertyPrefix, Map<String, String> configuration, String property, String refusal) {
    String value = configuration.get(property);
    if (value == null || value.isBlank()) {
      throw new ProviderConfigurationRejectedException(propertyPrefix + refusal);
    }
    return value;
  }

  AutraAcquiringAccount acquiringAccount() {
    return new AutraAcquiringAccount(
        accountId, documentId, merchantNotFoundStatus, authorizerRejectedMessage);
  }

  String bankingOwner() {
    String owner = ownerId;
    if (owner == null) {
      throw new IllegalStateException(
          "a configured Banking account names its ownerId, and this account configures no Banking");
    }
    return owner;
  }

  DisclosedAccount disclosure() {
    Map<String, List<String>> disclosed = new LinkedHashMap<>();
    disclosed.put(CLIENT_ID_PROPERTY, List.of(clientId));
    disclosed.put(CLIENT_SECRET_PROPERTY, List.of(clientSecret));
    disclosed.put(DOCUMENT_ID_PROPERTY, List.of(documentId));
    AutraBankingIdentity identity = banking;
    disclosed.put(
        AutraBankingIdentity.ACCOUNT_UUID,
        identity == null ? List.of() : List.of(identity.accountUuid()));
    disclosed.put(
        AutraBankingIdentity.TENANT_ID,
        identity == null ? List.of() : List.of(identity.tenantId()));
    String owner = ownerId;
    disclosed.put(OWNER_ID_PROPERTY, owner == null ? List.of() : List.of(owner));
    disclosed.put(AutraOauthFailure.SETTING, List.of(oauthFailure.name()));
    disclosed.put(AutraOauthFieldCasing.SETTING, List.of(oauthFieldCasing.name()));
    disclosed.put(
        AutraRequestShape.PRE_AUTHORIZATION_SETTING, List.of(preAuthorizationShape.name()));
    disclosed.put(AutraRequestShape.VOID_SETTING, List.of(voidShape.name()));
    disclosed.put(AutraAuthorizerMessage.SETTING, List.of(authorizerRejectedMessage));
    disclosed.put(AutraMerchantNotFound.SETTING, List.of(merchantNotFoundStatus.name()));
    disclosed.put(AutraSaleDecline.SETTING, List.of(saleDecline.name()));
    disclosed.put(AutraAcquirerReport.SETTING, List.of(acquirerReport.name()));
    String secret = webhookSecret;
    disclosed.put(AutraWebhookSecret.SETTING, secret == null ? List.of() : List.of(secret));
    disclosed.put(
        AutraIncubatingFeature.SETTING,
        incubating.isEmpty() ? List.of() : List.of(AutraIncubatingFeature.written(incubating)));
    return new DisclosedAccount(
        accountId, Redaction.redact(disclosed, ACCOUNT_FIELDS.secretKeys()));
  }

  private static @Nullable String theSecretItSignsWith(
      String propertyPrefix, @Nullable String configured) {
    try {
      return AutraWebhookSecret.of(propertyPrefix, configured);
    } catch (IllegalArgumentException rejected) {
      throw new ProviderConfigurationRejectedException(String.valueOf(rejected.getMessage()));
    }
  }

  private static <T> T refused(Supplier<T> reading) {
    try {
      return reading.get();
    } catch (IllegalArgumentException rejected) {
      throw new ProviderConfigurationRejectedException(String.valueOf(rejected.getMessage()));
    }
  }
}
