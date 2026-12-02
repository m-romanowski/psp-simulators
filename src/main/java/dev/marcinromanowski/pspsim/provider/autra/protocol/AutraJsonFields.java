package dev.marcinromanowski.pspsim.provider.autra.protocol;

import java.util.Optional;

public final class AutraJsonFields {

  private AutraJsonFields() {}

  public static Optional<String> textIn(AutraJson.JsonObject body, String name) {
    return body.text(name).filter(sent -> !sent.isBlank());
  }
}
