package dev.marcinromanowski.pspsim.provider.autra.pix.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.marcinromanowski.pspsim.kernel.NormalizedStatus;
import dev.marcinromanowski.pspsim.kernel.ObjectOrigin;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.InMemoryScenarioRules;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.KeyedExchangeLog;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.RecordedUnitsOfWork;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraApiCall;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraCallContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

class PixBankingChargeReadsTest {
  private static final TestRunId RUN = TestRunId.of("banking-read-unit");
  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final PixChargeAddress ADDRESS = new PixChargeAddress("owner", "bank", "native");
  private static final PixCharge CHARGE =
      new PixCharge(
          RUN,
          ADDRESS,
          "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
          "pix-key",
          new BigDecimal("20"),
          60,
          NOW,
          NOW.plusSeconds(60),
          "https://simulator.example/qr",
          "fp",
          "{}",
          ObjectOrigin.PROVIDER_API);
  private final PixBankingAccounts accounts = mock(PixBankingAccounts.class);
  private final PixCharges charges = mock(PixCharges.class);
  private final RecordedUnitsOfWork units = new RecordedUnitsOfWork();
  private final AutraPixBanking banking =
      new AutraPixBanking(
          accounts,
          mock(PixKeys.class),
          mock(PixSubscriptions.class),
          mock(PixBankingSecrets.class),
          mock(IdGenerator.class),
          units,
          charges,
          mock(KeyedExchangeLog.class),
          "https://simulator.example",
          new PixChargePage(payerTemplates()),
          new ScenarioEngine(new InMemoryScenarioRules()));

  @Test
  void creation_without_a_banking_identity_refuses_without_entering_the_operation() {
    var call = AutraApiCall.of("POST", AutraPixBanking.IMMEDIATE_PATH, Map.of(), Map.of(), "{}");
    var context = new AutraCallContext(RUN, "owner", NOW, ObjectOrigin.PROVIDER_API);
    assertThat(banking.createCharge(call, context).body().text()).contains("ACCOUNT_NOT_FOUND");
    assertThat(units.endings()).containsExactly(RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void get_reads_only_the_authenticated_banking_account_and_returns_current_state() {
    var context =
        new AutraCallContext(RUN, "owner", NOW.plusSeconds(60), ObjectOrigin.PROVIDER_API);
    assertThat(
            banking
                .getCharge(
                    AutraApiCall.of("GET", AutraPixBanking.CHARGE_PATH, Map.of(), Map.of(), ""),
                    "native",
                    context)
                .body()
                .text())
        .contains("CHARGE_NOT_FOUND");
    when(accounts.lock(RUN, "owner"))
        .thenReturn(Optional.of(new PixBankingAccounts.Account("bank", "tenant")));
    assertThat(
            banking
                .getCharge(
                    AutraApiCall.of("GET", AutraPixBanking.CHARGE_PATH, Map.of(), Map.of(), ""),
                    "missing",
                    context)
                .body()
                .httpStatus())
        .isEqualTo(404);
    when(charges.byVendorId(RUN, "owner", "bank", "native")).thenReturn(Optional.of(CHARGE));
    var result =
        banking.getCharge(
            AutraApiCall.of("GET", AutraPixBanking.CHARGE_PATH, Map.of(), Map.of(), ""),
            "native",
            context);
    assertThat(result.body().fields()).containsEntry("status", List.of("EXPIRED"));
    assertThat(result.providerObjectId()).isEqualTo(ADDRESS.encoded());
    assertThat(units.endings())
        .containsExactly(
            RecordedUnitsOfWork.Ending.KEPT,
            RecordedUnitsOfWork.Ending.KEPT,
            RecordedUnitsOfWork.Ending.KEPT);
  }

  @Test
  void state_batch_cursor_and_paged_reads_use_canonical_addresses() {
    when(charges.at(RUN, ADDRESS)).thenReturn(Optional.of(CHARGE));
    assertThat(banking.state(RUN, "native", NOW)).isEmpty();
    assertThat(banking.state(RUN, ADDRESS.encoded(), NOW))
        .get()
        .satisfies(
            state -> {
              assertThat(state.providerObjectId()).isEqualTo(ADDRESS.encoded());
              assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.PROCESSING);
              assertThat(state.updatedAt()).isEqualTo(NOW);
              assertThat(state.amount().number()).contains(new BigDecimal("20"));
              assertThat(state.currency()).isEqualTo("BRL");
              assertThat(state.ledger().operations()).isEmpty();
              assertThat(state.relatedObjects())
                  .containsEntry("accountId", "owner")
                  .containsEntry("accountUuid", "bank")
                  .containsEntry("chargeId", "native")
                  .containsEntry("txId", CHARGE.txId());
            });
    assertThat(banking.state(RUN, ADDRESS.encoded(), NOW.plusSeconds(60)))
        .get()
        .satisfies(
            state -> {
              assertThat(state.normalizedStatus()).isEqualTo(NormalizedStatus.FAILED);
              assertThat(state.updatedAt()).isEqualTo(NOW.plusSeconds(60));
            });
    when(charges.atAll(RUN, List.of(ADDRESS))).thenReturn(List.of(CHARGE));
    assertThat(banking.states(RUN, List.of("native", ADDRESS.encoded(), "pix-banking:bad"), NOW))
        .containsExactly(CHARGE.stateAt(NOW));
    verify(charges).atAll(RUN, List.of(ADDRESS));
    when(charges.arrival(RUN, ADDRESS)).thenReturn(Optional.of(7L));
    assertThat(banking.placeOf(RUN, ADDRESS.encoded()))
        .contains(new ProviderObjectCursor(7L, ADDRESS.encoded()));
    assertThat(banking.placeOf(RUN, "native")).isEmpty();
    var after = new ProviderObjectCursor(8L, "newer");
    when(charges.newestFirst(RUN, after, 3)).thenReturn(List.of(new ArrivalOf<>(7L, CHARGE)));
    assertThat(banking.newestFirst(RUN, after, 3, NOW))
        .singleElement()
        .satisfies(
            placed -> {
              assertThat(placed.at()).isEqualTo(new ProviderObjectCursor(7L, ADDRESS.encoded()));
              assertThat(placed.object().providerObjectId()).isEqualTo(ADDRESS.encoded());
            });
    assertThat(AutraPixBanking.ownsAddress(ADDRESS.encoded())).isTrue();
    assertThat(AutraPixBanking.ownsAddress("native")).isFalse();
  }

  @Test
  void the_payer_page_uses_the_same_address_and_reflects_expiry_without_executing_a_payment() {
    when(charges.at(RUN, ADDRESS)).thenReturn(Optional.of(CHARGE));
    assertThat(banking.payerPage(RUN, ADDRESS.encoded(), NOW))
        .get()
        .asString()
        .contains("ACTIVE", "20 BRL", CHARGE.txId(), CHARGE.expiresAt().toString());
    assertThat(banking.payerPage(RUN, ADDRESS.encoded(), NOW.plusSeconds(60)))
        .get()
        .asString()
        .contains("EXPIRED");
    assertThat(banking.payerPage(RUN, "native", NOW)).isEmpty();
    assertThat(banking.missingPayerPage()).contains("Charge not found");
    assertThat(AutraPixBanking.payerHeaders())
        .containsEntry("Cache-Control", "no-store")
        .containsEntry("X-Content-Type-Options", "nosniff");
  }

  @Test
  void the_payer_template_escapes_values_from_the_charge() {
    var charge =
        new PixCharge(
            RUN,
            ADDRESS,
            "<script>alert('pix')</script>",
            CHARGE.pixKey(),
            CHARGE.amount(),
            CHARGE.expirationSeconds(),
            NOW,
            CHARGE.expiresAt(),
            CHARGE.qrCode(),
            CHARGE.fingerprint(),
            CHARGE.originalResponse(),
            CHARGE.origin());
    when(charges.at(RUN, ADDRESS)).thenReturn(Optional.of(charge));
    assertThat(banking.payerPage(RUN, ADDRESS.encoded(), NOW))
        .get()
        .asString()
        .contains("&lt;script&gt;", "&lt;/script&gt;")
        .doesNotContain("<script>");
  }

  @Test
  void charges_block_identity_changes_and_are_counted_by_reset() {
    assertThat(banking.hasRuntime(RUN, "owner")).isFalse();
    when(charges.hasCharges(RUN, "owner")).thenReturn(true);
    assertThat(banking.hasRuntime(RUN, "owner")).isTrue();
    when(charges.clear(RUN)).thenReturn(2);
    when(charges.clearAll()).thenReturn(3);
    assertThat(banking.clear(RUN)).isEqualTo(2);
    assertThat(banking.clearAll()).isEqualTo(3);
  }

  private static SpringTemplateEngine payerTemplates() {
    var resolver = new ClassLoaderTemplateResolver();
    resolver.setPrefix("templates/");
    resolver.setCharacterEncoding("UTF-8");
    var engine = new SpringTemplateEngine();
    engine.setTemplateResolver(resolver);
    return engine;
  }
}
