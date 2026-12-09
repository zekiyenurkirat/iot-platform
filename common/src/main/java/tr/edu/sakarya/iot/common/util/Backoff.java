package tr.edu.sakarya.iot.common.util;

/** Yeniden bağlanma bekleme süresi: her başarısızlıkta iki katına çıkar, üst sınırı aşmaz; başarıdan sonra sıfırlanır. */
public final class Backoff {

    private final long initialMs;
    private final long maxMs;
    private long nextMs;

    public Backoff(long initialMs, long maxMs) {
        if (initialMs <= 0 || maxMs < initialMs) {
            throw new IllegalArgumentException("0 < başlangıç <= üst sınır olmalı");
        }
        this.initialMs = initialMs;
        this.maxMs = maxMs;
        this.nextMs = initialMs;
    }

    /** Şimdi beklenecek süre; sonraki çağrı için süreyi büyütür. */
    public long nextDelayMs() {
        long current = nextMs;
        nextMs = Math.min(maxMs, nextMs * 2);
        return current;
    }

    public void reset() {
        nextMs = initialMs;
    }
}
