package dev.marcinromanowski.pspsim.provider.autra.protocol;

import org.jspecify.annotations.Nullable;

public final class AutraOrders {

  private AutraOrders() {}

  public static @Nullable String theOrderIn(AutraJson.JsonObject body) {
    return AutraJsonFields.textIn(body, AutraFields.ORDER_ID).orElse(null);
  }
}
