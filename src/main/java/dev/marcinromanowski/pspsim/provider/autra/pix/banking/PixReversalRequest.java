package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.idempotency.FingerprintedRequest;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

record PixReversalRequest(
    String accountUuid,
    BrlAmount amount,
    PixReversalReason reason,
    Map<String, String> references,
    @Nullable String description,
    @Nullable String idempotencyKey) {
  static final String BUSINESS_KEY = "originalBusinessKey";
  static final String RECEIVED_ID = "originalReceivedId";
  static final String END_TO_END = "originalEndToEnd";
  static final String HEADER = "Idempotency-Key";
  static final String KEY_FIELD = "idempotencyKey";
  static final int LONGEST_KEY = 255;
  private static final List<String> REFERENCES = List.of(BUSINESS_KEY, RECEIVED_ID, END_TO_END);
  private static final Set<String> FIELDS =
      Set.of(
          "accountUuid",
          "amount",
          "reason",
          BUSINESS_KEY,
          RECEIVED_ID,
          END_TO_END,
          "description",
          KEY_FIELD);

  PixReversalRequest {
    references = Map.copyOf(references);
  }

  static PixReversalRequest parsed(AutraApiCall call) {
    AutraJson.JsonObject body =
        call.body()
            .orElseThrow(
                () -> new BankingInputRejected("BAD_REQUEST", "A JSON object is required."));
    if (!FIELDS.containsAll(body.members().keySet())) {
      throw new BankingInputRejected(
          "BAD_REQUEST",
          "This simulator accepts only accountUuid, amount, reason, originalBusinessKey,"
              + " originalReceivedId, originalEndToEnd, description and idempotencyKey.");
    }
    String account =
        body.text("accountUuid")
            .filter(value -> !value.isBlank())
            .orElseThrow(() -> new BankingInputRejected("BAD_REQUEST", "accountUuid is required."));
    BrlAmount amount =
        BrlAmount.of(body.number("amount").orElse(""))
            .orElseThrow(() -> new BankingInputRejected("INVALID_AMOUNT", BrlAmount.REFUSAL));
    PixReversalReason reason =
        body.text("reason")
            .flatMap(PixReversalReason::named)
            .orElseThrow(
                () ->
                    new BankingInputRejected(
                        "INVALID_REASON",
                        "reason must be REFUND, WITHDRAW_ERROR, MED_OPERATIONAL or MED_FRAUD."));
    Map<String, String> references = new LinkedHashMap<>();
    for (String reference : REFERENCES) {
      if (body.has(reference)) {
        references.put(
            reference,
            body.text(reference)
                .filter(value -> !value.isBlank() && storable(value))
                .orElseThrow(
                    () ->
                        new BankingInputRejected(
                            "BAD_REQUEST",
                            reference + " must be a non-blank string without NUL characters.")));
      }
    }
    if (references.isEmpty()) {
      throw new BankingInputRejected(
          "ORIGINAL_REQUIRED", ReversalRefusal.ORIGINAL_REQUIRED.message());
    }
    String description = null;
    if (body.has("description")) {
      description =
          body.text("description")
              .filter(PixReversalRequest::storable)
              .orElseThrow(
                  () ->
                      new BankingInputRejected(
                          "BAD_REQUEST", "description must be a string without NUL characters."));
    }
    return new PixReversalRequest(
        account, amount, reason, references, description, keyOf(call, body));
  }

  private static @Nullable String keyOf(AutraApiCall call, AutraJson.JsonObject body) {
    List<String> sent = new ArrayList<>();
    call.headers()
        .forEach(
            (name, values) -> {
              if (name.equalsIgnoreCase(HEADER)) {
                sent.addAll(values);
              }
            });
    if (body.has(KEY_FIELD)) {
      sent.add(
          body.text(KEY_FIELD)
              .orElseThrow(
                  () ->
                      new BankingInputRejected(
                          "INVALID_IDEMPOTENCY_KEY", "idempotencyKey must be a string.")));
    }
    if (sent.isEmpty()) {
      return null;
    }
    String key = sent.getFirst();
    if (key.isBlank()
        || !storable(key)
        || key.codePointCount(0, key.length()) > LONGEST_KEY
        || sent.stream().anyMatch(other -> !other.equals(key))) {
      throw new BankingInputRejected(
          "INVALID_IDEMPOTENCY_KEY",
          "The idempotency key must be non-blank, at most 255 characters, free of NUL"
              + " characters, and equal in the Idempotency-Key header and the idempotencyKey"
              + " field.");
    }
    return key;
  }

  private static boolean storable(String value) {
    return value.indexOf('\u0000') < 0;
  }

  Optional<String> reference(String name) {
    return Optional.ofNullable(references.get(name));
  }

  FingerprintedRequest fingerprinted() {
    Map<String, List<String>> form = new LinkedHashMap<>();
    form.put("accountUuid", List.of(accountUuid));
    form.put("amount", List.of(amount.compared()));
    form.put("reason", List.of(reason.name()));
    references.forEach((name, value) -> form.put(name, List.of(value)));
    if (description != null) {
      form.put("description", List.of(description));
    }
    return new FingerprintedRequest("POST", AutraPixBanking.REVERSALS_PATH, form);
  }
}
