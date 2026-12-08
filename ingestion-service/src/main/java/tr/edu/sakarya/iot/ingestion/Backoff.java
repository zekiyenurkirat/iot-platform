package tr.edu.sakarya.iot.ingestion;

/** Yeniden bağlanma bekleme süresi: her başarısızlıkta iki katına çıkar, üst sınırı aşmaz; başarıdan sonra sıfırlanır. */
final class Backoff {

    private final long initialMs;
    private final long maxMs;
    private long nextMs;

    Backoff(long initialMs, long maxMs) {
        if (initialMs <= 0 || maxMs < initialMs) {
            throw new IllegalArgumentException("0 < başlangıç <= üst sınır olmalı");
        }
        this.initialMs = initialMs;
        this.maxMs = maxMs;
        this.nextMs = initialMs;
    }

    /** Şimdi beklenecek süre; sonraki çağrı için süreyi büyütür. */
    long nextDelayMs() {
        long current = nextMs;
        nextMs = Math.min(maxMs, nextMs * 2);
        return current;
    }

    void reset() {
        nextMs = initialMs;
    }
}
