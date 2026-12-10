package tr.edu.sakarya.iot.processing;

import java.time.Instant;
import java.util.Map;
import java.util.OptionalLong;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Veritabanı katmanı. İş mantığı (BatchProcessor) yalnızca bu arayüzü bilir; gerçek gerçekleştirimi JDBC'dir
 * ({@link JdbcReadingStore}), testlerde bellekte çalışan bir sahtesi kullanılır (SOLID: bağımlılığın tersine çevrilmesi).
 */
public interface ReadingStore extends AutoCloseable {

    /**
     * {@code work}'ü TEK veritabanı işleminde çalıştırır: normal biçimde dönerse COMMIT, istisna fırlatırsa
     * ROLLBACK (hiçbir satır kalmaz).
     */
    <T> T inTransaction(TxWork<T> work) throws StoreException;

    /** Flyway ile uygulanmış şemanın en az {@code requiredVersion} sürümünde olduğunu doğrular (yanlış veritabanı koruması). */
    void verifySchema(int requiredVersion) throws StoreException;

    @Override
    void close();

    @FunctionalInterface
    interface TxWork<T> {
        T run(Tx tx) throws StoreException;
    }

    /** Açık bir işlem içindeki veritabanı adımları. */
    interface Tx {

        /** Eşik tablosunun o anki içeriği (her toplu işlemin başında okunur; ADR-0007). */
        Map<SensorType, Threshold> thresholds() throws StoreException;

        /** Cihaz yoksa kaydeder; varsa kayıtlı sensör tipini döndürür (mesajdaki tiple çelişirse kabul edilmez). */
        DeviceCheck ensureDevice(SensorReading reading) throws StoreException;

        /**
         * {@code INSERT ... ON CONFLICT (event_id) DO NOTHING RETURNING id}. Satır eklendiyse yeni id'yi, bu eventId
         * zaten varsa (mükerrer) boş döndürür.
         *
         * @param receivedAt bu satırın yazıldığı an; her mesaj için ayrı verilir (ADR-0007)
         */
        OptionalLong insertReading(SensorReading reading, InboundRecord source, Instant receivedAt) throws StoreException;

        /**
         * Okuma eklenmediğinde engellenen mükerreri kaydeder (duplicate_events); neden, satırın geldiği Kafka konumuyla
         * karşılaştırılarak belirlenir.
         *
         * @return satır eklendiyse true; bu Kafka konumu (zamanıyla) zaten kayıtlıysa false
         */
        boolean insertDuplicate(SensorReading reading, InboundRecord source, Instant detectedAt) throws StoreException;

        /** Alarm yazar; bu okuma için alarm zaten varsa eklemez. Eklendiyse true. */
        boolean insertAlarm(long readingId, String message, Instant createdAt) throws StoreException;

        /** Reddedilen mesajı kaydeder; aynı (konu, bölüm, offset) zaten varsa eklemez. Eklendiyse true. */
        boolean insertRejected(InboundRecord record, String reason) throws StoreException;
    }

    /**
     * @param accepted       cihaz bu okuma için uygun (yeni kaydedildi ya da tipi aynı)
     * @param registeredType veritabanındaki kayıtlı sensör tipi
     */
    record DeviceCheck(boolean accepted, String registeredType) {
    }
}
