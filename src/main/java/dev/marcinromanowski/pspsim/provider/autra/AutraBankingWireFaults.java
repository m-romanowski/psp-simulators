package dev.marcinromanowski.pspsim.provider.autra;

import dev.marcinromanowski.pspsim.kernel.spi.ProviderWireAnswer;
import dev.marcinromanowski.pspsim.kernel.spi.WireFault;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraFields;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJson;
import dev.marcinromanowski.pspsim.provider.autra.protocol.AutraJsonWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class AutraBankingWireFaults {

  static final String BANKING = "/v1/banking";

  private AutraBankingWireFaults() {}

  static boolean covers(String address) {
    return address.equals(BANKING) || address.startsWith(BANKING + "/");
  }

  static ProviderWireAnswer theAnswerTo(WireFault fault) {
    return switch (fault) {
      case AN_ADDRESS_THIS_PROVIDER_DOES_NOT_SERVE ->
          answer(404, "NOT_FOUND", "This Banking address is not served by this simulator.");
      case A_METHOD_THIS_ADDRESS_DOES_NOT_ANSWER ->
          answer(405, "METHOD_NOT_ALLOWED", "This Banking address does not answer this method.");
      case A_FAILURE_NOTHING_ELSE_ANSWERED -> answer(500, "INTERNAL_ERROR", "Falha interna.");
    };
  }

  private static ProviderWireAnswer answer(int status, String code, String message) {
    Map<String, AutraJson> error = new LinkedHashMap<>();
    error.put(AutraFields.CODE, AutraJson.text(code));
    error.put(AutraFields.MSG, AutraJson.text(message));
    return new ProviderWireAnswer.InThisProvidersOwnWords(
        status,
        AutraFields.JSON,
        AutraJsonWriter.toBytes(
            AutraJson.object(
                Map.of(AutraFields.ERRORS, AutraJson.array(List.of(AutraJson.object(error)))))));
  }
}
