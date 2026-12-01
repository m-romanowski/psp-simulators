package dev.marcinromanowski.pspsim.provider.autra;

import java.util.Optional;

final class AutraJsonFields {

  private AutraJsonFields() {}

  static Optional<String> textIn(AutraJson.JsonObject body, String name) {
    return body.text(name)
        .filter(sent -> !sent.isBlank());
  }
}
