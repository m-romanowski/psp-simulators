package dev.marcinromanowski.pspsim.kernel.spi;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public sealed interface ProcessingStates {

  record NoneOfThem(String reason) implements ProcessingStates {

    public NoneOfThem {
      if (reason.isBlank()) {
        throw new IllegalArgumentException(
            "a provider that answers no operation with a processing state must say, in its own"
                + " words, what its contract publishes instead of one, because a tester told only"
                + " that the state is absent cannot tell a contract that forbids it from a build"
                + " that has not reached it");
      }
    }
  }

  record OnTheseOperations(Set<String> operations, Map<String, String> faultedOnlyToSucceed)
      implements ProcessingStates {

    public OnTheseOperations {
      if (operations.isEmpty()) {
        throw new IllegalArgumentException(
            "a provider that names no operation reaches no processing state, and must say so as "
                + NoneOfThem.class.getSimpleName()
                + " with the words its contract uses");
      }
      for (Map.Entry<String, String> named : faultedOnlyToSucceed.entrySet()) {
        if (!operations.contains(named.getKey())) {
          throw new IllegalArgumentException(
              "operation "
                  + named.getKey()
                  + " is declared to settle a faulted processing answer only as a success, and"
                  + " the same declaration reaches no processing state on it");
        }
        if (named.getValue().isBlank()) {
          throw new IllegalArgumentException(
              "a provider that settles a faulted processing answer of "
                  + named.getKey()
                  + " only as a success must say, in its own words, why it comes to rest with no"
                  + " failure code");
        }
      }
      operations = Set.copyOf(new LinkedHashSet<>(operations));
      faultedOnlyToSucceed = Map.copyOf(faultedOnlyToSucceed);
    }

    public OnTheseOperations whereAFaultedAnswerOnlySucceedsOn(String operation, String because) {
      Map<String, String> named = new LinkedHashMap<>(faultedOnlyToSucceed);
      named.put(operation, because);
      return new OnTheseOperations(operations, named);
    }
  }

  static ProcessingStates noneOfThem(String reason) {
    return new NoneOfThem(reason);
  }

  static OnTheseOperations onTheseOperations(String... operations) {
    return new OnTheseOperations(new LinkedHashSet<>(List.of(operations)), Map.of());
  }

  default boolean reachedBy(String operation) {
    return this instanceof OnTheseOperations named && named.operations().contains(operation);
  }

  default Optional<String> whyAFaultedAnswerOfItComesToRestWithNoCode(String operation) {
    return this instanceof OnTheseOperations named
        ? Optional.ofNullable(named.faultedOnlyToSucceed().get(operation))
        : Optional.empty();
  }
}
