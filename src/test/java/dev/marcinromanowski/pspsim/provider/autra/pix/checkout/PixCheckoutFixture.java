package dev.marcinromanowski.pspsim.provider.autra.pix.checkout;

import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.ids.IdGenerator;
import dev.marcinromanowski.pspsim.kernel.scenario.ScenarioEngine;
import dev.marcinromanowski.pspsim.kernel.spi.ArrivalOf;
import dev.marcinromanowski.pspsim.kernel.spi.ProviderObjectCursor;
import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import dev.marcinromanowski.pspsim.kernel.transaction.UnitOfWork;
import dev.marcinromanowski.pspsim.kernel.webhook.WebhookDispatcher;
import dev.marcinromanowski.pspsim.provider.autra.AutraDoubles;
import dev.marcinromanowski.pspsim.provider.autra.acquiring.AutraStatus;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class PixCheckoutFixture {

  private final Payments stored = new Payments();
  private AutraPixPayments payments = stored;

  public static PixCheckoutFixture countingCallsInto(Map<String, Integer> calls) {
    PixCheckoutFixture fixture = new PixCheckoutFixture();
    fixture.payments =
        AutraPixPayments.class.cast(
            Proxy.newProxyInstance(
                AutraPixPayments.class.getClassLoader(),
                new Class<?>[] {AutraPixPayments.class},
                (proxy, called, arguments) -> {
                  calls.merge(called.getName(), 1, Integer::sum);
                  try {
                    return called.invoke(fixture.stored, arguments);
                  } catch (InvocationTargetException thrownInside) {
                    throw thrownInside.getCause();
                  }
                }));
    return fixture;
  }

  Payments payments() {
    return stored;
  }

  public boolean isEmpty(TestRunId run) {
    return payments.newestFirst(run, null, 1).isEmpty();
  }

  public AutraPixCheckout facade(
      PixCheckoutAccounts accounts,
      PixCheckoutSessions sessions,
      PixCheckoutCallbackConfiguration configuration,
      WebhookDispatcher dispatcher,
      IdGenerator ids,
      ScenarioEngine scenarios,
      SimulatorClock clock,
      UnitOfWork unitOfWork) {
    AutraCallbacks callbacks =
        new AutraCallbacks(payments, configuration, dispatcher, new AutraDoubles.CountingIds());
    CreatePixCheckout checkout = new CreatePixCheckout(payments, sessions, ids, scenarios);
    return new AutraPixCheckout(
        sessions,
        checkout,
        new PixCheckoutOrigination(accounts, sessions, checkout, clock),
        new PixCheckoutReads(payments),
        payments,
        new CompletePixPayment(payments, callbacks, unitOfWork),
        new SettlePixPayment(payments, callbacks, unitOfWork),
        callbacks);
  }

  static final class Payments implements AutraPixPayments {

    private final Map<String, AutraPixPayment> stored = new LinkedHashMap<>();
    private final Map<String, Long> arrivedAt = new LinkedHashMap<>();
    private String movedByAnotherRequestFirst = "";

    private String losingTo = "";

    Payments movedByAnotherRequestFirst(String pixId, String nativeStatus) {
      movedByAnotherRequestFirst = pixId;
      losingTo = nativeStatus;
      return this;
    }

    private String removedByAnotherRequestFirst = "";

    Payments removedByAnotherRequestFirst(String pixId) {
      removedByAnotherRequestFirst = pixId;
      return this;
    }

    private boolean removedFirst(String key, String pixId) {
      if (!pixId.equals(removedByAnotherRequestFirst)) {
        return false;
      }
      removedByAnotherRequestFirst = "";
      stored.remove(key);
      arrivedAt.remove(key);
      return true;
    }

    @Override
    public boolean insertIfAbsent(AutraPixPayment payment) {
      String key = AutraDoubles.placeKey(payment.testRunId(), payment.pixId());
      if (stored.containsKey(key)) {
        return false;
      }
      stored.put(key, payment);
      arrivedAt.put(key, Long.valueOf(AutraDoubles.theNextArrival()));
      return true;
    }

    @Override
    public Optional<AutraPixPayment> findById(TestRunId testRunId, String pixId) {
      return Optional.ofNullable(stored.get(AutraDoubles.placeKey(testRunId, pixId)));
    }

    @Override
    public List<AutraPixPayment> allById(TestRunId testRunId, List<String> pixIds) {
      List<AutraPixPayment> found = new ArrayList<>();
      for (String pixId : new LinkedHashSet<>(pixIds)) {
        findById(testRunId, pixId).ifPresent(found::add);
      }
      return List.copyOf(found);
    }

    @Override
    public boolean moveFromPendingTo(AutraPixPayment payment, String nativeStatus, Instant at) {
      String key = AutraDoubles.placeKey(payment.testRunId(), payment.pixId());
      AutraPixPayment held = stored.get(key);
      if (held == null || !AutraStatus.PENDING.equals(held.nativeStatus())) {
        return false;
      }
      if (removedFirst(key, payment.pixId())) {
        return false;
      }
      if (payment.pixId().equals(movedByAnotherRequestFirst)) {
        movedByAnotherRequestFirst = "";
        stored.put(key, held.movedTo(losingTo, at));
        return false;
      }
      stored.put(key, held.movedTo(nativeStatus, at));
      return true;
    }

    @Override
    public boolean moveFromAuthorizedToSettled(AutraPixPayment payment, Instant at) {
      String key = AutraDoubles.placeKey(payment.testRunId(), payment.pixId());
      AutraPixPayment held = stored.get(key);
      if (held == null || !AutraStatus.AUTHORIZED.equals(held.nativeStatus())) {
        return false;
      }
      if (removedFirst(key, payment.pixId())) {
        return false;
      }
      if (payment.pixId().equals(movedByAnotherRequestFirst)) {
        movedByAnotherRequestFirst = "";
        stored.put(key, held.movedTo(losingTo, at));
        return false;
      }
      stored.put(key, held.movedTo(AutraStatus.SETTLED, at));
      return true;
    }

    @Override
    public Optional<ProviderObjectCursor> placeOf(TestRunId testRunId, String pixId) {
      Long arrival = arrivedAt.get(AutraDoubles.placeKey(testRunId, pixId));
      return arrival == null
          ? Optional.empty()
          : Optional.of(new ProviderObjectCursor(arrival.longValue(), pixId));
    }

    @Override
    public List<ArrivalOf<AutraPixPayment>> newestFirst(
        TestRunId testRunId, @Nullable ProviderObjectCursor after, int limit) {
      long walkingBackFrom = ProviderObjectCursor.walkingBackFrom(after);
      List<ArrivalOf<AutraPixPayment>> found = new ArrayList<>();
      for (AutraPixPayment pix : stored.values()) {
        long arrival =
            arrivedAt.get(AutraDoubles.placeKey(pix.testRunId(), pix.pixId())).longValue();
        if (pix.testRunId().equals(testRunId) && arrival < walkingBackFrom) {
          found.add(new ArrivalOf<>(arrival, pix));
        }
      }
      found.sort((left, right) -> Long.compare(right.arrival(), left.arrival()));
      return List.copyOf(found.subList(0, Math.min(limit, found.size())));
    }

    @Override
    public int clear(TestRunId testRunId) {
      int cleared = 0;
      for (String key : List.copyOf(stored.keySet())) {
        if (stored.get(key).testRunId().equals(testRunId)) {
          stored.remove(key);
          arrivedAt.remove(key);
          cleared++;
        }
      }
      return cleared;
    }

    @Override
    public int clearAll() {
      int cleared = stored.size();
      stored.clear();
      arrivedAt.clear();
      return cleared;
    }
  }
}
