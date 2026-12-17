# Pix Banking Errors

Envelope `{"errors":[{"code":"...","msg":"..."}]}` unless stated. Evidence:
[evidence classes](../../../core/README.md#evidence-classes). Acquiring codes:
[../acquiring/errors.md](../acquiring/errors.md).

| Status | Code                              | Route                                    | Cause                                                                                                   | Evidence |
|--------|-----------------------------------|------------------------------------------|---------------------------------------------------------------------------------------------------------|----------|
| `400`  | `BAD_REQUEST`                     | EVP POST, charge POST, reversal POST and listing, subscription PUT | extra fields, wrong JSON types, an unreadable JSON object; a NUL in a reversal's `description` or reference or in a subscription `secret`; listing: no `accountUuid`, an invalid or blank filter | simulator decision; the listing's `400` without `accountUuid` is published rule |
| `400`  | `INVALID_KEY_TYPE`                | EVP POST                                 | a type other than `EVP`, missing, or not a string                                                       | simulator decision |
| `400`  | `INVALID_AMOUNT`                  | charge POST, reversal POST               | not a positive JSON number with at most 10 integer digits and 2 decimal places                          | reversal POST code: published rule; charge POST and the bounds: simulator decision |
| `400`  | `INVALID_PIX_KEY`                 | charge POST                              | `pixKey` not an active EVP key of the account                                                           | simulator decision |
| `400`  | `INVALID_EXPIRATION`              | charge POST                              | `expirationSeconds` not a positive integer, or an unsupported timestamp                                 | simulator decision |
| `400`  | `INVALID_IDEMPOTENCY_KEY`         | charge POST, reversal POST               | charge: not ASCII alphanumeric of 26 to 35; reversal: blank, over 255, NUL, or body and header differ   | simulator decision |
| `400`  | `INVALID_REASON`                  | reversal POST                            | not one of the four reasons                                                                             | published rule |
| `400`  | `ORIGINAL_REQUIRED`               | reversal POST                            | no original reference                                                                                   | published rule |
| `400`  | `INVALID_URL`                     | subscription PUT                         | not an HTTP or HTTPS URL with a host and no user information                                            | simulator decision |
| `400`  | `SECRET_TOO_SHORT`                | subscription PUT                         | `secret` under 32 characters                                                                            | simulator decision |
| `400`  | `INVALID_EVENT_TYPE`              | subscription PUT                         | an unsupported type, or a reversal type named before `reversal-event-filter` ([Event Filters](webhooks.md#event-filters)) | simulator decision |
| `400`  | `UNSUPPORTED_DOMAIN`              | subscription PUT                         | a domain other than `pix-payments`                                                                      | simulator decision |
| `400`  | `UNSUPPORTED_AUTH`                | subscription PUT                         | `auth` other than `NONE`                                                                                | simulator decision |
| `401`  | none: `{"errors":[{"msg":"Invalid or expired bearer token."}]}` | every `/v1/banking` route | missing, invalid or expired bearer                                                  | simulator decision |
| `404`  | `ACCOUNT_NOT_FOUND`               | EVP routes, charge POST, reversal POST and listing, subscription PUT | an unknown or foreign `{accountId}` or `accountUuid`, or an account without a Banking identity          | simulator decision |
| `404`  | `CHARGE_NOT_FOUND`                | charge GET, payer Pay                    | a missing or foreign charge; Pay with a malformed `testRunId`                                           | simulator decision |
| `404`  | `ORIGINAL_NOT_FOUND`              | reversal POST                            | the deciding reference matches no receipt, names an unpaid charge, or is `originalReceivedId`          | published rule; for `originalReceivedId`: simulator decision |
| `404`  | `REVERSAL_NOT_FOUND`              | reversal GET                             | unknown or malformed id, another account's reversal, a different or blank `accountUuid`                | published rule |
| `404`  | `NOT_FOUND`                       | any `/v1/banking` route not served       | unknown route                                                                                           | open defect ([unanswered requests](../../../design-constraints/unanswered-requests.md#what-a-provider-answers); `AutraBankingWireFaults.theAnswerTo`) |
| `405`  | `METHOD_NOT_ALLOWED`              | any `/v1/banking` route                  | unsupported method                                                                                      | open defect ([unanswered requests](../../../design-constraints/unanswered-requests.md#what-a-provider-answers); `AutraBankingWireFaults.theAnswerTo`) |
| `409`  | `IDEMPOTENCY_CONFLICT`            | charge POST                              | the key was used with different validated data                                                          | simulator decision |
| `409`  | `CHARGE_EXPIRED`                  | payer Pay                                | payment at or after `expiresAt` (`AutraPixBanking`)                                                    | simulator decision (the payer page is this simulator's) |
| `409`  | `REFUND_WINDOW_EXPIRED`           | reversal POST                            | `REFUND` after 90 days                                                                                  | published rule (code and length); start at `paidAt`: vendor correspondence |
| `409`  | `MED_WINDOW_EXPIRED`              | reversal POST                            | `MED_OPERATIONAL` or `MED_FRAUD` after 80 days                                                          | published rule (code and length); start at `paidAt`: vendor correspondence |
| `422`  | `END_TO_END_YEAR_OUT_OF_RANGE`    | reversal POST                            | the run clock outside 1970–9999                                                                         | simulator decision |
| `422`  | `REVERSAL_REJECTED`               | reversal POST                            | the sum or the balance; the reversal is stored `FAILED`                                                 | vendor correspondence; `msg` texts: simulator decision |
| `500`  | `INTERNAL_ERROR`, `msg` `Falha interna.` | any `/v1/banking` route           | a failure nothing answered                                                                              | open defect ([unanswered requests](../../../design-constraints/unanswered-requests.md#what-a-provider-answers); `AutraBankingWireFaults.theAnswerTo`) |

`/v1/banking-other` is outside the namespace. Never answered: `400 AMOUNT_EXCEEDS_ORIGINAL` and
`409 ORIGINAL_BUSINESS_KEY_MISSING` ([Request and Rules](reversals.md#request-and-rules)). The payer page answers `404`
for a malformed `testRunId` ([Payer Webview](charges.md#payer-webview)).
