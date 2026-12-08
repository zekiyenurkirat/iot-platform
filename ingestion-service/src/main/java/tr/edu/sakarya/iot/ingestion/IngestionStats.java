package tr.edu.sakarya.iot.ingestion;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Sayaçlar (bellekte; servis yeniden başlayınca sıfırlanır). Kayıpsızlık kanıtı bu sayaçlara değil, veritabanındaki
 * satır sayısına dayanır.
 *
 * <p>Yeniden bağlanma olmadığı sürece: alınan = Kafka'ya yazılan + reddedilen + bekleyen. Yeniden bağlanınca
 * broker onaylanmamışları tekrar yolladığı için "alınan" aynı mesajı birden fazla sayabilir.
 */
public final class IngestionStats {

    private final AtomicLong received = new AtomicLong();
    private final AtomicLong kafkaWritten = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong kafkaFailed = new AtomicLong();
    private final AtomicLong processingErrors = new AtomicLong();
    private final AtomicLong acksSent = new AtomicLong();
    private final AtomicLong reconnects = new AtomicLong();
    private final AtomicLong staleIgnored = new AtomicLong();
    private final AtomicLong discardedOnReset = new AtomicLong();

    void received() {
        received.incrementAndGet();
    }

    void kafkaWritten() {
        kafkaWritten.incrementAndGet();
    }

    void rejected() {
        rejected.incrementAndGet();
    }

    void kafkaFailed() {
        kafkaFailed.incrementAndGet();
    }

    void processingError() {
        processingErrors.incrementAndGet();
    }

    void ackSent() {
        acksSent.incrementAndGet();
    }

    void reconnected() {
        reconnects.incrementAndGet();
    }

    /** Eski bağlantıya ait bir varış ya da tamamlama yok sayıldı. */
    void staleIgnored() {
        staleIgnored.incrementAndGet();
    }

    void discardedOnReset(long count) {
        discardedOnReset.addAndGet(count);
    }

    public long receivedCount() {
        return received.get();
    }

    public long kafkaWrittenCount() {
        return kafkaWritten.get();
    }

    public long rejectedCount() {
        return rejected.get();
    }

    public long kafkaFailedCount() {
        return kafkaFailed.get();
    }

    public long processingErrorCount() {
        return processingErrors.get();
    }

    public long acksSentCount() {
        return acksSent.get();
    }

    public long reconnectCount() {
        return reconnects.get();
    }

    public long staleIgnoredCount() {
        return staleIgnored.get();
    }

    public long discardedOnResetCount() {
        return discardedOnReset.get();
    }

    /** Tek satırlık dönemsel log metni. */
    public String line(int pending) {
        return "alınan=" + received.get() + " kafkaya_yazılan=" + kafkaWritten.get() + " reddedilen=" + rejected.get()
                + " kafka_hatası=" + kafkaFailed.get() + " bekleyen=" + pending + " gönderilen_onay=" + acksSent.get()
                + " yeniden_bağlanma=" + reconnects.get();
    }
}
