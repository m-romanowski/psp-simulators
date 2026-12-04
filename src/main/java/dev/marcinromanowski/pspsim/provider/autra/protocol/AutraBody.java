package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.spi.KeyedAnswer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record AutraBody(int httpStatus, @Nullable AutraJson json, String rendered) {

  public static AutraBody of(int httpStatus, AutraJson json) {
    return new AutraBody(httpStatus, json, AutraJsonWriter.toText(json));
  }

  public static AutraBody restored(int httpStatus, String rendered) {
    return new AutraBody(
        httpStatus,
        AutraJsonReader.objectIn(rendered)
            .orElseThrow(
                () -> new IllegalStateException("The stored Autra response is not a JSON object.")),
        rendered);
  }

  public static AutraBody nothingRendered() {
    return new AutraBody(0, null, "");
  }

  public @Nullable String contentType() {
    return json == null ? null : AutraFields.JSON;
  }

  public byte[] bytes() {
    return rendered.getBytes(StandardCharsets.UTF_8);
  }

  public String text() {
    return rendered;
  }

  public @Nullable KeyedAnswer asAKeyedAnswer() {
    AutraJson rendered = json;
    return rendered == null ? null : new KeyedAnswer(httpStatus, rendered.flatten());
  }

  public Map<String, List<String>> fields() {
    AutraJson rendered = json;
    return rendered == null ? Map.of() : rendered.flatten();
  }
}
