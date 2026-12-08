package dev.marcinromanowski.pspsim.kernel.audit;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;
import dev.marcinromanowski.pspsim.kernel.ProviderId;
import java.util.List;

public sealed interface AuditPage {

  record Listed(List<AuditRecord> records) implements AuditPage {

    public Listed {
      records = List.copyOf(records);
    }
  }

  record NoSuchCursor() implements AuditPage {}

  static AuditPage of(AuditReads reads, ProviderId provider, AuditQuery query) {
    String after = query.after();
    if (after != null && !ANulCharacter.isAbsentFrom(after)) {
      return new NoSuchCursor();
    }
    return reads.pageOf(provider, query);
  }
}
