package tr.edu.sakarya.iot.processing;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.common.util.LogSanitizer;
import tr.edu.sakarya.iot.processing.ProcessingStats.Counts;
import tr.edu.sakarya.iot.processing.ReadingStore.DeviceCheck;
import tr.edu.sakarya.iot.processing.ReadingStore.Tx;

/**
 * Projenin çekirdeği: bir grup Kafka kaydını TEK veritabanı işleminde işler.
 *
 * <p>Her kayıt için sıra: (1) bozuksa {@code rejected_messages}; (2) cihaz yoksa kaydet; (3)
 * {@code INSERT ... ON CONFLICT (event_id) DO NOTHING RETURNING id}; (4) satır eklendiyse eşik kontrolü ve gerekirse
 * alarm, eklenmediyse (mükerrer) yalnızca sayaç. Böylece aynı mesaj kaç kez gelirse gelsin tek satır ve en çok bir
 * alarm oluşur.
 *
 * <p>Bu sınıf Kafka offset'ine dokunmaz: {@link #process} hata fırlatmadan dönmüşse tüm kayıtlar COMMIT edilmiştir
 * ve ancak o zaman çağıran offset'i kaydeder.
 *
 * <p>Hata yönetimi ({@link StoreException.Kind}): geçici hata aynen yukarı fırlatılır (çağıran bekleyip tekrar
 * dener); kayıt kaynaklı (DATA) hata olursa grup geri alınır ve kayıtlar tek tek işlenir, sorunlu kayıt reddedilir.
 */
public final class BatchProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(BatchProcessor.class);
    private static final int LOG_BODY_CHARS = 200;

    private final ReadingStore store;
    private final ProcessingStats stats;
    private final Clock clock;
    private final RecordDecoder decoder = new RecordDecoder();

    /**
     * COMMIT edilmiş cihazlar (deviceId → sensör tipi). Her mesajda cihaz için veritabanına gitmemek içindir; yalnızca
     * COMMIT'ten sonra güncellenir, herhangi bir hatada temizlenir (geri alınmış bir cihaz kaydını "var" sanmayalım).
     */
    private final Map<String, SensorType> knownDevices = new HashMap<>();

    public BatchProcessor(ReadingStore store, ProcessingStats stats, Clock clock) {
        this.store = store;
        this.stats = stats;
        this.clock = clock;
    }

    /** Bir işlemin sonucu: sayaçlar, yeni cihazlar ve (COMMIT'ten sonra yazılacak) ret logları. */
    private record Outcome(Counts counts, Map<String, SensorType> newDevices, List<String> rejectionLogs) {
    }

    private record Item(InboundRecord record, RecordDecoder.Decoded decoded) {
    }

    /**
     * @throws StoreException geçici hata (çağıran yeniden dener), yapılandırma hatası ya da reddedilemeyen kayıt;
     *                        bu durumda hiçbir şey kaydedilmiş sayılmamalı ve offset ilerletilmemelidir
     */
    public void process(List<InboundRecord> records) throws StoreException {
        List<Item> items = new ArrayList<>(records.size());
        for (InboundRecord record : records) {
            items.add(new Item(record, decoder.decode(record.value())));
        }
        stats.batch();
        try {
            apply(runInTransaction(items));
            return;
        } catch (StoreException e) {
            knownDevices.clear();
            stats.error();
            if (e.kind() != StoreException.Kind.DATA) {
                throw e;
            }
            LOG.warn("Toplu işlem veri hatasıyla geri alındı ({} kayıt); kayıtlar tek tek işlenecek: {}",
                    items.size(), LogSanitizer.clean(e.getMessage(), 200));
        }
        stats.fallback();
        for (Item item : items) {
            processSingly(item);
        }
    }

    /** Toplu işlem başarısız olunca: tek kaydı kendi işleminde dene; yine veri hatasıysa reddet. */
    private void processSingly(Item item) throws StoreException {
        try {
            apply(runInTransaction(List.of(item)));
        } catch (StoreException e) {
            knownDevices.clear();
            stats.error();
            if (e.kind() != StoreException.Kind.DATA) {
                throw e;
            }
            String reason = "veritabani hatasi: " + LogSanitizer.clean(e.getMessage(), 300);
            apply(store.inTransaction(tx -> {
                tx.insertRejected(item.record(), reason);
                return new Outcome(new Counts(1, 0, 0, 0, 1), Map.of(), List.of(rejectionLog(item.record(), reason)));
            }));
        }
    }

    private Outcome runInTransaction(List<Item> items) throws StoreException {
        return store.inTransaction(tx -> handle(tx, items));
    }

    private Outcome handle(Tx tx, List<Item> items) throws StoreException {
        Map<SensorType, Threshold> thresholds = tx.thresholds();   // her toplu işlemin başında taze okunur
        Map<String, SensorType> newDevices = new HashMap<>();
        List<String> rejectionLogs = new ArrayList<>();
        int saved = 0;
        int duplicates = 0;
        int alarms = 0;
        int rejected = 0;

        for (Item item : items) {
            if (!item.decoded().isValid()) {
                rejected += reject(tx, item.record(), item.decoded().reason(), rejectionLogs);
                continue;
            }
            SensorReading reading = item.decoded().reading();

            SensorType knownType = knownDevices.containsKey(reading.deviceId())
                    ? knownDevices.get(reading.deviceId()) : newDevices.get(reading.deviceId());
            if (knownType == null) {
                DeviceCheck check = tx.ensureDevice(reading);
                if (!check.accepted()) {
                    rejected += reject(tx, item.record(), "cihaz " + reading.deviceId() + " kayitli tipi "
                            + check.registeredType() + ", mesajdaki tip " + reading.sensorType(), rejectionLogs);
                    continue;
                }
                newDevices.put(reading.deviceId(), reading.sensorType());
            } else if (knownType != reading.sensorType()) {
                rejected += reject(tx, item.record(), "cihaz " + reading.deviceId() + " kayitli tipi "
                        + knownType + ", mesajdaki tip " + reading.sensorType(), rejectionLogs);
                continue;
            }

            // Her satır KENDİ yazılma anını alır (toplu işlemin başlangıç anını değil): N9 gecikme ölçümü için
            OptionalLong id = tx.insertReading(reading, clock.instant());
            if (id.isEmpty()) {
                duplicates++;   // ON CONFLICT satır vermedi: bu eventId zaten kayıtlı → alarm da üretilmez
                continue;
            }
            saved++;

            Threshold threshold = thresholds.get(reading.sensorType());
            if (threshold == null) {
                throw new StoreException(StoreException.Kind.FATAL,
                        "thresholds tablosunda " + reading.sensorType() + " için eşik yok");
            }
            Optional<String> alarm = ThresholdEvaluator.evaluate(reading.sensorType(), reading.value(), threshold);
            if (alarm.isPresent() && tx.insertAlarm(id.getAsLong(), alarm.get(), clock.instant())) {
                alarms++;
            }
        }
        return new Outcome(new Counts(items.size(), saved, duplicates, alarms, rejected), newDevices, rejectionLogs);
    }

    private int reject(Tx tx, InboundRecord record, String reason, List<String> rejectionLogs) throws StoreException {
        tx.insertRejected(record, reason);
        rejectionLogs.add(rejectionLog(record, reason));
        return 1;
    }

    private static String rejectionLog(InboundRecord r, String reason) {
        String body = r.value() == null ? "(boş)" : LogSanitizer.clean(new String(r.value(), StandardCharsets.UTF_8),
                LOG_BODY_CHARS);
        return "kaynak=" + LogSanitizer.clean(r.topic(), 80) + "/" + r.partition() + "/" + r.offset()
                + " neden=[" + LogSanitizer.clean(reason, 300) + "] gövde(en çok " + LOG_BODY_CHARS + " karakter)=" + body;
    }

    /** COMMIT başarılı oldu: şimdi sayaçları, cihaz önbelleğini ve logları güncelle. */
    private void apply(Outcome outcome) {
        stats.add(outcome.counts());
        knownDevices.putAll(outcome.newDevices());
        for (String line : outcome.rejectionLogs()) {
            LOG.error("Mesaj reddedildi ve rejected_messages'a yazıldı: {}", line);
        }
    }
}
