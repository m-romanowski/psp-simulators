package dev.marcinromanowski.pspsim.provider.autra.protocol;

import java.util.Set;

public final class AutraFields {

  private AutraFields() {}

  public static final String GRANT_TYPE = "grant_type";

  public static final String CLIENT_CREDENTIALS = "client_credentials";

  public static final String AUTHORIZATION = "Authorization";

  public static final String BASIC = "Basic ";

  public static final String BEARER = "Bearer ";

  public static final String ACCESS_TOKEN = "accessToken";

  public static final String TOKEN_TYPE = "tokenType";

  public static final String EXPIRES_IN = "expiresIn";

  public static final String ACCESS_TOKEN_SNAKE = "access_token";

  public static final String TOKEN_TYPE_SNAKE = "token_type";

  public static final String EXPIRES_IN_SNAKE = "expires_in";

  public static final String OAUTH_ERROR = "error";

  public static final String ERRORS = "errors";

  public static final String CODE = "code";

  public static final String MSG = "msg";

  public static final String DOCUMENT_ID = "documentId";

  public static final String TRANSACTIONAL_TOKEN = "transactionalToken";

  public static final String TRANSACTION_TYPE = "transactionType";

  public static final String CURRENCY = "currency";

  public static final String AMOUNT = "amount";

  public static final String INSTALLMENTS = "installments";

  public static final String ORDER_ID = "orderId";

  public static final String CARD = "card";

  public static final String TOKEN_DATA = "tokenData";

  public static final String RECURRING_DATA = "recurringData";

  public static final String SLUG_TOKEN = "slugToken";

  public static final String SLUG_STORED_CARD = "slugStoredCard";

  public static final String PAYMENT_ID_UPPERCASE_D = "paymentID";

  public static final String PAYMENT_ID_LOWERCASE_D = "paymentId";

  public static final String STATUS = "status";

  public static final String TYPE = "type";

  public static final String VOID_RETRYABLE = "voidRetryable";

  public static final String REFUNDED_AMOUNT = "refundedAmount";

  public static final String TRANSACTION_METHOD = "transactionMethod";

  public static final String MASKED_CARD = "maskedCard";

  public static final String BRAND_REFERENCE_ID = "brandReferenceId";

  public static final String CREATED_AT = "createdAt";

  public static final String UPDATED_AT = "updatedAt";

  public static final String EVENTS = "events";

  public static final String ERROR_CODE = "errorCode";

  public static final String AT = "at";

  public static final String ITEMS = "items";

  public static final String PAGE = "page";

  public static final String LIMIT = "limit";

  public static final String HAS_MORE = "hasMore";

  public static final String FROM = "from";

  public static final String TO = "to";

  public static final String INCLUDE_RECURRING = "includeRecurring";

  public static final String MERCHANT_DOCUMENT_HEADER = "X-Merchant-Document";

  public static final String CARD_METHOD = "CARD";

  public static final String TOKEN_METHOD = "TOKEN";

  public static final String AUTHORIZATION_CODE = "authorizationCode";

  public static final String RRN = "rrn";

  public static final String CREDIT = "CREDIT";

  public static final String DEBIT = "DEBIT";

  public static final String HOSTED_CARD_SESSION_ID = "hostedCardSessionId";

  public static final String HOSTED_CARD_URL = "hostedCardUrl";

  public static final String TOKEN_EXPIRATION_DATE = "tokenExpirationDate";

  public static final String BRAND = "brand";

  public static final String FIRST4 = "first4";

  public static final String LAST4 = "last4";

  public static final String EXPIRATION_MONTH = "expirationMonth";

  public static final String EXPIRATION_YEAR = "expirationYear";

  public static final String NICKNAME = "nickname";

  public static final String PIX_ID = "pixId";

  public static final String QR_CODE = "qrCode";

  public static final String EXPIRES_AT = "expiresAt";

  public static final String DESCRIPTION = "description";

  public static final String EVENT_ID = "eventId";

  public static final String EVENT_TYPE = "eventType";

  public static final String OCCURRED_AT = "occurredAt";

  public static final String TENANT_ID = "tenantId";

  public static final String USER_DOCUMENT = "userDocument";

  public static final String OWNER_ID = "ownerId";

  public static final String COUNTERPARTY_NAME = "counterpartyName";

  public static final String OPERATION_DATA = "operationData";

  public static final String SUBJECT = "subject";

  public static final String PRODUCT_TYPE = "productType";

  public static final String PAYLOAD = "payload";

  public static final String TRANSACTION_STATUS = "transactionStatus";

  public static final String TOTAL_AMOUNT = "totalAmount";

  public static final String SLUG = "slug";

  public static final String MUID = "muid";

  public static final String PAYOUT_ID = "payoutId";

  public static final String EXPECTED_SETTLEMENT_DATE = "expectedSettlementDate";

  public static final String PIX = "PIX";

  public static final String JSON = "application/json";

  public static final Set<String> SENSITIVE_HEADERS = Set.of("authorization");

  public static final Set<String> SENSITIVE_REQUEST_FIELDS =
      Set.of(
          "secret",
          "auth.password",
          "auth.token",
          "auth.value",
          TRANSACTIONAL_TOKEN,
          CARD,
          CARD + ".number",
          CARD + ".cardNumber",
          CARD + ".cvv",
          CARD + ".securityCode",
          CARD + ".holderName",
          CARD + ".expirationDate");

  public static final Set<String> SENSITIVE_RESPONSE_FIELDS =
      Set.of(
          "secret",
          TRANSACTIONAL_TOKEN,
          ACCESS_TOKEN,
          ACCESS_TOKEN_SNAKE,
          HOSTED_CARD_URL,
          QR_CODE);

  public static final Set<String> SENSITIVE_DELIVERY_FIELDS =
      Set.of(
          COUNTERPARTY_NAME,
          "operationData.payer.name",
          "operationData.payer.document",
          "operationData.payer.bank",
          "operationData.payer.branch",
          "operationData.payer.account",
          "operationData.creditor.name",
          "operationData.creditor.document",
          "operationData.creditor.bank",
          "operationData.creditor.branch",
          "operationData.creditor.account");
}
