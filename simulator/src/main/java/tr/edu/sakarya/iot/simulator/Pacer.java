package tr.edu.sakarya.iot.simulator;

import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.concurrent.locks.LockSupport;

/**
 * Gönderim hızını ayarlar: her mesaj bir "zaman dilimine" yerleştirilir (dilim aralığı = 1 / hız).
 *
 * <p>Önde isek uyur, gerideysek beklemeden gönderir (ortalama hız tutar). Çok geride kalırsak (örn. geri basınç
 * yüzünden uzun beklemeden sonra) birikmiş mesajları art arda boşaltmak yerine takvimi şimdiye sıfırlar; bu,
 * brokera ani yığılma yapmayı önler. Zaman ve uyuma dışarıdan verilir, böylece test gerçek zamana ihtiyaç duymaz.
 */
final class Pacer {

    /** Bu kadardan fazla geri kalınırsa takvim sıfırlanır (100 ms). */
    static final long MAX_LAG_NANOS = 100_000_000L;

    private final long intervalNanos;
    private final LongSupplier nanoTime;
    private final LongConsumer sleeper;
    private long next;
    private boolean started;

    Pacer(double ratePerSecond, LongSupplier nanoTime, LongConsumer sleeper) {
        if (ratePerSecond <= 0) {
            throw new IllegalArgumentException("Hız 0'dan büyük olmalı");
        }
        this.intervalNanos = Math.max(1L, (long) (1_000_000_000d / ratePerSecond));
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
    }

    static Pacer real(double ratePerSecond) {
        return new Pacer(ratePerSecond, System::nanoTime, LockSupport::parkNanos);
    }

    /** Her mesajdan önce çağrılır; sıra gelene kadar bekler. */
    void awaitNextSlot() {
        long now = nanoTime.getAsLong();
        if (!started) {
            next = now;
            started = true;
        }
        long remaining = next - now;
        while (remaining > 0 && !Thread.currentThread().isInterrupted()) {
            sleeper.accept(remaining);
            remaining = next - nanoTime.getAsLong();
        }
        if (remaining < -MAX_LAG_NANOS) {
            next = nanoTime.getAsLong();
        }
        next += intervalNanos;
    }
}
