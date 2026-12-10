package tr.edu.sakarya.iot.processing;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Sayaçlar (bellekte; servis yeniden başlayınca sıfırlanır). Kayıpsızlık ve mükerrersizlik kanıtı bu sayaçlara değil,
 * veritabanındaki satır sayısına dayanır.
 *
 * <p>Sayaçlar yalnızca işlem COMMIT edildikten sonra artar; geri alınan ya da yeniden denenen bir toplu işlem
 * sayaçları şişirmez. Bu yüzden kesintisiz çalışmada her zaman:
 * {@code alınan = kaydedilen + mükerrer + reddedilen + reddedilen_zaten_kayıtlı}. "reddedilen" yalnızca
 * rejected_messages'a gerçekten eklenen satırları sayar (kaydedilen/mükerrer ayrımının aynısı).
 *
 * <p>Servis, veritabanı COMMIT'inden sonra ama Kafka offset kaydından önce çökerse, yeniden okunan mesajlar
 * "mükerrer" sayılır; bu yüzden kesintili çalışmada mükerrer sayacı simülatörün gönderdiği mükerrer sayısından
 * büyük olabilir (ADR-0007). Doğru ölçüt her zaman satır sayısıdır.
 */
public final class ProcessingStats {

    private final AtomicLong received = new AtomicLong();
    private final AtomicLong saved = new AtomicLong();
    private final AtomicLong duplicates = new AtomicLong();
    private final AtomicLong alarms = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final AtomicLong rejectedAlreadyRecorded = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private final AtomicLong batches = new AtomicLong();
    private final AtomicLong fallbacks = new AtomicLong();
    private final AtomicLong offsetCommits = new AtomicLong();
    private final AtomicLong commitFailures = new AtomicLong();

    /** Bir işlemin (COMMIT edilmiş) sonucu. */
    public record Counts(int received, int saved, int duplicates, int alarms, int rejected, int rejectedAlreadyRecorded) {
    }

    void add(Counts c) {
        received.addAndGet(c.received());
        saved.addAndGet(c.saved());
        duplicates.addAndGet(c.duplicates());
        alarms.addAndGet(c.alarms());
        rejected.addAndGet(c.rejected());
        rejectedAlreadyRecorded.addAndGet(c.rejectedAlreadyRecorded());
    }

    void error() {
        errors.incrementAndGet();
    }

    void batch() {
        batches.incrementAndGet();
    }

    void fallback() {
        fallbacks.incrementAndGet();
    }

    void offsetCommitted() {
        offsetCommits.incrementAndGet();
    }

    void commitFailed() {
        commitFailures.incrementAndGet();
    }

    public long receivedCount() {
        return received.get();
    }

    public long savedCount() {
        return saved.get();
    }

    public long duplicateCount() {
        return duplicates.get();
    }

    public long alarmCount() {
        return alarms.get();
    }

    public long rejectedCount() {
        return rejected.get();
    }

    public long rejectedAlreadyRecordedCount() {
        return rejectedAlreadyRecorded.get();
    }

    public long errorCount() {
        return errors.get();
    }

    public long batchCount() {
        return batches.get();
    }

    public long fallbackCount() {
        return fallbacks.get();
    }

    public long offsetCommitCount() {
        return offsetCommits.get();
    }

    public long commitFailureCount() {
        return commitFailures.get();
    }

    /** Tek satırlık dönemsel log metni. */
    public String line() {
        return "alınan=" + received.get() + " kaydedilen=" + saved.get() + " mükerrer=" + duplicates.get()
                + " alarm=" + alarms.get() + " reddedilen=" + rejected.get()
                + " reddedilen_zaten_kayıtlı=" + rejectedAlreadyRecorded.get() + " hata=" + errors.get()
                + " toplu_işlem=" + batches.get() + " geri_dönüş=" + fallbacks.get()
                + " offset_kaydı=" + offsetCommits.get();
    }
}
