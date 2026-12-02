package dev.marcinromanowski.pspsim.provider.autra;

import org.jspecify.annotations.Nullable;

final class AutraOrders {

  private AutraOrders() {}

  static @Nullable String theOrderIn(AutraJson.JsonObject body) {
    return AutraJsonFields.textIn(body, AutraFields.ORDER_ID).orElse(null);
  }
}
