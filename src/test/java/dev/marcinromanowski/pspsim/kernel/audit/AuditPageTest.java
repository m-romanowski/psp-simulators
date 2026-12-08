package dev.marcinromanowski.pspsim.kernel.audit;

import static org.assertj.core.api.Assertions.assertThat;

import dev.marcinromanowski.pspsim.kernel.ProviderId;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AuditPageTest {

  private static final ProviderId PROVIDER = ProviderId.of("aprovider");

  private static final TestRunId RUN = TestRunId.of("audit-page");

  private final List<String> asked = new ArrayList<>();

  private final AuditReads reads =
      (AuditReads)
          Proxy.newProxyInstance(
              AuditReads.class.getClassLoader(),
              new Class<?>[] {AuditReads.class},
              (proxy, method, arguments) -> {
                asked.add(String.valueOf(((AuditQuery) arguments[1]).after()));
                return new AuditPage.Listed(List.of());
              });

  @Test
  void a_cursor_holding_a_nul_is_answered_as_a_cursor_the_run_does_not_hold() {
    String nul = String.valueOf((char) 0);

    for (String after : List.of(nul, "aud" + nul + "_1", "aud_1" + nul)) {
      assertThat(AuditPage.of(reads, PROVIDER, after(after)))
          .isEqualTo(new AuditPage.NoSuchCursor());
    }
    assertThat(asked).isEmpty();
    assertThat(AuditPage.of(reads, PROVIDER, after("aud_1")))
        .isEqualTo(new AuditPage.Listed(List.of()));
    assertThat(AuditPage.of(reads, PROVIDER, after(null)))
        .isEqualTo(new AuditPage.Listed(List.of()));
    assertThat(asked).containsExactly("aud_1", "null");
  }

  private static AuditQuery after(String cursor) {
    return AuditQuery.of(
        new DeclaredAuditQuery(
            null, null, null, null, null, null, null, null, null, null, null, cursor, null),
        RUN);
  }
}
