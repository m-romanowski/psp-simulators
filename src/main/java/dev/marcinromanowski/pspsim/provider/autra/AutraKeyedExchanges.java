package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangePage;
import dev.marcinromanowski.pspsim.kernel.idempotency.KeyedExchangeQuery;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedObservation;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;

interface AutraKeyedExchanges {

  void observed(KeyedObservation observation);

  KeyedExchangePage exchanges(KeyedExchangeQuery query);

  void clear(TestRunId testRunId);

  void clearAll();
}
