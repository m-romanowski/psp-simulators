package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.math.BigDecimal;
import java.util.Optional;

interface PixReceipts {
  void record(PixCharge charge, PixReceipt receipt, PixReceivedEvent event);

  Optional<PixReceivedEvent> event(TestRunId run, PixChargeAddress address);

  BigDecimal balance(TestRunId run, String owner, String account);

  int debit(TestRunId run, String owner, String account, BigDecimal amount);

  int clear(TestRunId run);

  int clearAll();
}
