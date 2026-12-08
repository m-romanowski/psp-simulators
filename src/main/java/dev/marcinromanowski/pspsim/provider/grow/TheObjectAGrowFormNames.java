package dev.marcinromanowski.pspsim.provider.grow;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.util.Optional;

final class TheObjectAGrowFormNames {

  private TheObjectAGrowFormNames() {}

  static Optional<GrowTransaction> theTransaction(
      GrowTransactions transactions,
      TestRunId testRunId,
      String merchantId,
      String transactionId,
      String transactionToken) {
    if (eitherHoldsANul(transactionId, transactionToken)) {
      return Optional.empty();
    }
    return transactions.find(testRunId, merchantId, transactionId, transactionToken);
  }

  static Optional<GrowPaymentProcess> theProcess(
      GrowPaymentProcesses processes, TestRunId testRunId, String processId, String processToken) {
    if (eitherHoldsANul(processId, processToken)) {
      return Optional.empty();
    }
    return processes.find(testRunId, processId, processToken);
  }

  static Optional<GrowPaymentProcess> theProcessOfTheTransaction(
      GrowPaymentProcesses processes,
      TestRunId testRunId,
      String merchantId,
      String transactionId,
      String transactionToken) {
    if (eitherHoldsANul(transactionId, transactionToken)) {
      return Optional.empty();
    }
    return processes.findByTransaction(testRunId, merchantId, transactionId, transactionToken);
  }

  private static boolean eitherHoldsANul(String id, String token) {
    return !ANulCharacter.isAbsentFrom(id) || !ANulCharacter.isAbsentFrom(token);
  }
}
