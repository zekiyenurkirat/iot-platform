package tr.edu.sakarya.iot.processing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Testler için bellekte çalışan veritabanı. Gerçek PostgreSQL'in iki özelliğini taklit eder: (1) UNIQUE(event_id) +
 * ON CONFLICT DO NOTHING, (2) işlem: istisna fırlarsa yapılan her şey geri alınır (çalışma kopyası atılır).
 * Hata enjekte edilebilir.
 */
final class FakeStore implements ReadingStore {

    record Row(long id, String deviceId, double value, Instant measuredAt, Instant receivedAt) {
    }

    record Alarm(long readingId, String message) {
    }

    record Duplicate(UUID eventId, String deviceId, String cause, long offset) {
    }

    /** Bir işlemin görebildiği/değiştirebildiği durum. */
    private static final class State {
        final Map<UUID, Row> readings = new LinkedHashMap<>();
        final Map<String, String> devices = new HashMap<>();
        final List<Alarm> alarms = new ArrayList<>();
        final Map<String, String> rejected = new LinkedHashMap<>();
        final Map<UUID, String> sources = new HashMap<>();              // satırın geldiği Kafka konumu
        final Map<String, Duplicate> duplicates = new LinkedHashMap<>();   // anahtar: Kafka konumu (UNIQUE)
        long nextId = 1;

        State copy() {
            State s = new State();
            s.readings.putAll(readings);
            s.devices.putAll(devices);
            s.alarms.addAll(alarms);
            s.rejected.putAll(rejected);
            s.sources.putAll(sources);
            s.duplicates.putAll(duplicates);
            s.nextId = nextId;
            return s;
        }
    }

    private State committed = new State();
    Map<SensorType, Threshold> thresholds = defaultThresholds();

    // sayaçlar ve hata enjeksiyonu
    int transactions;
    int committedTransactions;
    int thresholdReads;
    int ensureDeviceCalls;
    int transientFailuresBeforeWork;   // bu kadar işlem, iş çalışmadan geçici hatayla başarısız olur
    int transientFailuresAtCommit;     // bu kadar işlem, iş TAMAMEN çalıştıktan sonra COMMIT'te başarısız olur
    final Set<UUID> poisonEvents = new HashSet<>();   // bu eventId'yi yazmak her zaman DATA hatası verir
    final Set<UUID> fatalEvents = new HashSet<>();    // bu eventId'yi yazmak FATAL hata verir
    boolean failDuplicateWrites;                     // mükerrer kaydı yazılırken geçici hata

    static Map<SensorType, Threshold> defaultThresholds() {
        Map<SensorType, Threshold> m = new EnumMap<>(SensorType.class);
        m.put(SensorType.TEMPERATURE, new Threshold(10, 50));
        m.put(SensorType.HUMIDITY, new Threshold(20, 80));
        m.put(SensorType.VIBRATION, new Threshold(0, 10));
        return m;
    }

    // --- test için okuma yardımcıları (yalnızca COMMIT edilmiş durum) ---
    int readingCount() {
        return committed.readings.size();
    }

    Row readingOf(UUID eventId) {
        return committed.readings.get(eventId);
    }

    List<Row> readingsInOrder() {
        return new ArrayList<>(committed.readings.values());
    }

    int alarmCount() {
        return committed.alarms.size();
    }

    List<Alarm> alarms() {
        return List.copyOf(committed.alarms);
    }

    Map<String, String> devices() {
        return Map.copyOf(committed.devices);
    }

    /** Anahtar konu/bölüm/offset; tablodaki teklik anahtarındaki Kafka zamanı burada gösterilmez. */
    Map<String, String> rejected() {
        Map<String, String> result = new LinkedHashMap<>();
        committed.rejected.forEach((key, reason) -> result.put(key.substring(0, key.lastIndexOf('/')), reason));
        return result;
    }

    int rejectedRows() {
        return committed.rejected.size();
    }

    List<Duplicate> duplicates() {
        return List.copyOf(committed.duplicates.values());
    }

    /** V5'ten önce yazılmış satır gibi: Kafka konumu kayıtlı değil. */
    void forgetSource(UUID eventId) {
        committed.sources.remove(eventId);
    }

    private static String position(InboundRecord r) {
        return r.topic() + "/" + r.partition() + "/" + r.offset() + "/" + r.timestamp();
    }

    void registerDevice(String deviceId, SensorType type) {
        committed.devices.put(deviceId, type.name());
    }

    @Override
    public <T> T inTransaction(TxWork<T> work) throws StoreException {
        transactions++;
        if (transientFailuresBeforeWork > 0) {
            transientFailuresBeforeWork--;
            throw new StoreException(StoreException.Kind.TRANSIENT, "bağlantı koptu (sahte)");
        }
        State working = committed.copy();
        T result = work.run(new FakeTx(working));
        if (transientFailuresAtCommit > 0) {
            transientFailuresAtCommit--;
            throw new StoreException(StoreException.Kind.TRANSIENT, "COMMIT başarısız (sahte)");
        }
        committed = working;
        committedTransactions++;
        return result;
    }

    @Override
    public void verifySchema(int requiredVersion) {
    }

    @Override
    public void close() {
    }

    private final class FakeTx implements Tx {
        private final State s;

        FakeTx(State s) {
            this.s = s;
        }

        @Override
        public Map<SensorType, Threshold> thresholds() {
            thresholdReads++;
            return Map.copyOf(thresholds);
        }

        @Override
        public DeviceCheck ensureDevice(SensorReading r) {
            ensureDeviceCalls++;
            String registered = s.devices.get(r.deviceId());
            if (registered == null) {
                s.devices.put(r.deviceId(), r.sensorType().name());
                return new DeviceCheck(true, r.sensorType().name());
            }
            return new DeviceCheck(registered.equals(r.sensorType().name()), registered);
        }

        @Override
        public OptionalLong insertReading(SensorReading r, InboundRecord source, Instant receivedAt) throws StoreException {
            if (fatalEvents.contains(r.eventId())) {
                throw new StoreException(StoreException.Kind.FATAL, "yetki yok (sahte)");
            }
            if (poisonEvents.contains(r.eventId())) {
                throw new StoreException(StoreException.Kind.DATA, "geçersiz değer (sahte)");
            }
            if (s.readings.containsKey(r.eventId())) {
                return OptionalLong.empty();   // ON CONFLICT (event_id) DO NOTHING
            }
            long id = s.nextId++;
            s.readings.put(r.eventId(), new Row(id, r.deviceId(), r.value(), r.timestamp(), receivedAt));
            s.sources.put(r.eventId(), position(source));
            return OptionalLong.of(id);
        }

        @Override
        public boolean insertDuplicate(SensorReading r, InboundRecord source, Instant detectedAt) throws StoreException {
            if (failDuplicateWrites) {
                throw new StoreException(StoreException.Kind.TRANSIENT, "mükerrer kaydı yazılamadı (sahte)");
            }
            String original = s.sources.get(r.eventId());
            String cause = original == null ? "BILINMIYOR"
                    : original.equals(position(source)) ? "YENIDEN_OKUMA" : "TEKRAR_GONDERIM";
            return s.duplicates.putIfAbsent(position(source),
                    new Duplicate(r.eventId(), r.deviceId(), cause, source.offset())) == null;
        }

        @Override
        public boolean insertAlarm(long readingId, String message, Instant createdAt) {
            for (Alarm a : s.alarms) {
                if (a.readingId() == readingId) {
                    return false;   // UNIQUE(reading_id)
                }
            }
            s.alarms.add(new Alarm(readingId, message));
            return true;
        }

        @Override
        public boolean insertRejected(InboundRecord record, String reason) {
            String key = position(record);
            return s.rejected.putIfAbsent(key, reason) == null;
        }
    }
}
