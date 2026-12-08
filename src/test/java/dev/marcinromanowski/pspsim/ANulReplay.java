package dev.marcinromanowski.pspsim;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;

public record ANulReplay(
    String where,
    String method,
    String path,
    SequencedMap<String, String> headers,
    @Nullable String body) {

  public ANulReplay {
    headers = Collections.unmodifiableSequencedMap(new LinkedHashMap<>(headers));
  }

  public String reproduction() {
    StringBuilder said = new StringBuilder(method).append(' ').append(path);
    headers.forEach((name, value) -> said.append("\n  ").append(name).append(": ").append(value));
    if (body != null) {
      said.append("\n\n  ").append(body.replace("\u0000", "<NUL>"));
    }
    return said.toString();
  }
}
