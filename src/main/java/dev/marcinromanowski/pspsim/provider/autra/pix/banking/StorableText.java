package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

final class StorableText {
  private StorableText() {}

  static boolean admits(String value) {
    return value.indexOf('\u0000') < 0;
  }
}
