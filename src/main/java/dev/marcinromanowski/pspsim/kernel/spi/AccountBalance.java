package dev.marcinromanowski.pspsim.kernel.spi;

import java.math.BigDecimal;

public record AccountBalance(
    String accountId, String accountReference, String currency, BigDecimal balance) {}
