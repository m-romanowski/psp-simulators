package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.spi.KeyedAnswer;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record AutraBody(int httpStatus, @Nullable AutraJson json) {

  public static AutraBody of(int httpStatus, AutraJson json) {
    return new AutraBody(httpStatus, json);
  }

  public static AutraBody nothingRendered() {
    return new AutraBody(0, null);
  }

  public @Nullable String contentType() {
    return json == null ? null : AutraFields.JSON;
  }

  public byte[] bytes() {
    AutraJson rendered = json;
    return rendered == null ? new byte[0] : AutraJsonWriter.toBytes(rendered);
  }

  public String text() {
    AutraJson rendered = json;
    return rendered == null ? "" : AutraJsonWriter.toText(rendered);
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
