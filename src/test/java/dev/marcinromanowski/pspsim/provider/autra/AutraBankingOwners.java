package dev.marcinromanowski.pspsim.provider.autra;

final class AutraBankingOwners {
  private AutraBankingOwners() {}

  static String documentOf(String bankingAccountUuid) {
    return String.valueOf(Long.parseLong(bankingAccountUuid.substring(24), 16));
  }

  static String documentFor(String client) {
    return String.valueOf(Integer.toUnsignedLong(client.hashCode()));
  }
}
