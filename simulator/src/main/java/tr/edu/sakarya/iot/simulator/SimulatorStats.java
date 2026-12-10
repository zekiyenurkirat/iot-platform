package tr.edu.sakarya.iot.simulator;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Sayaçlar (adım planı, "atlanmaması gereken noktalar" 4): gönderilen benzersiz, gönderilen mükerrer,
 * onaylanan (PUBACK geldi), hata.
 *
 * <p>Değişmez kural: toplam gönderilen = onaylanan + hata + onaysız (bekleyen). Onay callback'leri Paho'nun
 * kendi iş parçacıklarında çalıştığı için sayaçlar atomiktir.
 */
public final class SimulatorStats {

    private final AtomicLong uniqueSent = new AtomicLong();
    private final AtomicLong duplicateSent = new AtomicLong();
    private final AtomicLong acknowledged = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicReference<String> firstFailure = new AtomicReference<>();

    void recordUniqueSent() {
        uniqueSent.incrementAndGet();
    }

    void recordDuplicateSent() {
        duplicateSent.incrementAndGet();
    }

    void recordAcknowledged() {
        acknowledged.incrementAndGet();
    }

    /** Hata sayılır ve mesaj YENİDEN DENENMEZ (ADR-0003). İlk hatanın nedeni özet için saklanır. */
    void recordFailed(Throwable cause) {
        failed.incrementAndGet();
        firstFailure.compareAndSet(null, describe(cause));
    }

    public long uniqueSent() {
        return uniqueSent.get();
    }

    public long duplicateSent() {
        return duplicateSent.get();
    }

    public long totalSent() {
        return uniqueSent.get() + duplicateSent.get();
    }

    public long acknowledged() {
        return acknowledged.get();
    }

    public long failed() {
        return failed.get();
    }

    /** Gönderildi ama henüz ne onay ne hata geldi. Bitişte hâlâ > 0 ise "onaysız"dır. */
    public long pending() {
        return totalSent() - acknowledged.get() - failed.get();
    }

    public String firstFailure() {
        return firstFailure.get();
    }

    private static String describe(Throwable cause) {
        if (cause == null) {
            return "bilinmeyen hata";
        }
        String message = cause.getMessage();
        return cause.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }
}
