package tr.edu.sakarya.iot.simulator;

import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/** Sahte saat: uyumak gerçekten beklemez, sadece sahte zamanı ilerletir. Pacer testlerini hızlı ve kesin yapar. */
final class FakeClock {

    long now;
    long sleptTotal;

    LongSupplier nano() {
        return () -> now;
    }

    LongConsumer sleeper() {
        return nanos -> {
            now += nanos;
            sleptTotal += nanos;
        };
    }
}
