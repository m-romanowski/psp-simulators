package dev.marcinromanowski.pspsim.provider.autra.protocol;

import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.time.Instant;

public record AutraCallContext(
    TestRunId testRunId, String accountId, Instant now, ObjectOrigin origin) {}
