package dev.marcinromanowski.pspsim.kernel.spi;

import dev.marcinromanowski.pspsim.kernel.ANulCharacter;

public final class ObjectActionControl {

  private ObjectActionControl() {}

  public static ObjectActionOutcome perform(SimulatorProvider module, ObjectActionRequest request) {
    ObjectActions declared = module.objectActions();
    if (!declared.offers(request.action())) {
      return ObjectActionOutcome.notOffered(declared, request.action());
    }
    if (!ANulCharacter.isAbsentFrom(request.providerObjectId())) {
      return new ObjectActionOutcome.NoSuchObject();
    }
    return module.act(request);
  }
}
