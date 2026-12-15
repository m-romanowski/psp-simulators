package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.idempotency.KeyRole;
import java.util.List;

public record DeclaredKey(
    String name,
    KeyRole role,
    KeyCarriage carriedIn,
    String scopedBy,
    KeyClaim whileItIsHeld,
    List<String> operations) {

  public DeclaredKey {
    if (name.isBlank()) {
      throw new IllegalArgumentException(
          "a declared key with no name names nothing a client sends, so an inspector row drawn"
              + " from it could never be matched to a request");
    }
    if (scopedBy.isBlank()) {
      throw new IllegalArgumentException(
          "key "
              + name
              + " must say, in this provider's own words, what its repeat is compared against:"
              + " the core owns what a repeat does under each role and only the provider knows"
              + " what counts as a repeat");
    }
    for (String operation : operations) {
      if (operation.isBlank()) {
        throw new IllegalArgumentException(
            "key "
                + name
                + " names a blank operation, which no recorded request carries, so that part of"
                + " the declaration would cover nothing");
      }
    }
    operations = List.copyOf(operations);
  }

  public boolean covers(String operation) {
    return operations.isEmpty() || operations.contains(operation);
  }

  public boolean overlaps(DeclaredKey other) {
    if (!name.equals(other.name)) {
      return false;
    }
    if (operations.isEmpty() || other.operations.isEmpty()) {
      return true;
    }
    for (String operation : operations) {
      if (other.operations.contains(operation)) {
        return true;
      }
    }
    return false;
  }
}
