package tr.edu.sakarya.iot.simulator;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongSupplier;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;

/**
 * Simülatörün ana döngüsü: cihazları sırayla dolaşır, okuma üretir, yayınlar; ardından (belirlenen olasılıkla)
 * AYNI mesajı bir kez daha yayınlar. Hız {@link Pacer} ile, tekrar kararı {@link DuplicatePolicy} ile verilir.
 *
 * <p>Yayın hatasında mesaj yeniden denenmez; hata sayılır (ADR-0003). Kapanışta havadaki mesajların onayı
 * belirli bir süre beklenir, gelmeyenler "onaysız" sayılır.
 */
public final class Simulator {

    private static final long DRAIN_POLL_NANOS = Duration.ofMillis(5).toNanos();

    private final SimulatorConfig config;
    private final long seed;
    private final DeviceCatalog catalog;
    private final ReadingGenerator generator;
    private final DuplicatePolicy duplicates;
    private final MessagePublisher publisher;
    private final Pacer pacer;
    private final SimulatorStats stats;
    private final ReadingJson json = new ReadingJson();
    private final LongSupplier nanoTime;
    private volatile boolean stopRequested;

    Simulator(SimulatorConfig config, long seed, DeviceCatalog catalog, ReadingGenerator generator,
              DuplicatePolicy duplicates, MessagePublisher publisher, Pacer pacer, SimulatorStats stats,
              LongSupplier nanoTime) {
        this.config = config;
        this.seed = seed;
        this.catalog = catalog;
        this.generator = generator;
        this.duplicates = duplicates;
        this.publisher = publisher;
        this.pacer = pacer;
        this.stats = stats;
        this.nanoTime = nanoTime;
    }

    /**
     * Ctrl+C gibi bir durumda üretimi durdurur; {@link #run()} o ana kadarki sayılarla özet döndürür.
     * Hata ve onaysız mesaj yoksa bu bir sorun sayılmaz (çıkış kodu 130, "YARIDA KESİLDİ").
     */
    public void requestStop() {
        stopRequested = true;
    }

    public RunSummary run() {
        long start = nanoTime.getAsLong();
        publisher.connect();
        RunSummary.Outcome outcome = RunSummary.Outcome.COMPLETED;
        try {
            for (long i = 0; i < config.count(); i++) {
                if (stopRequested) {
                    outcome = RunSummary.Outcome.INTERRUPTED;
                    break;
                }
                if (!publisher.isConnected()) {
                    outcome = RunSummary.Outcome.CONNECTION_LOST;
                    break;
                }
                DeviceCatalog.Device device = catalog.at(i);
                SensorReading reading = generator.next(device);
                String topic = "sensors/" + device.deviceId() + "/" + device.sensorType().name();
                String payload = json.toJson(reading);

                send(topic, payload, false);
                if (duplicates.shouldDuplicate()) {
                    // Gerçek bir yeniden gönderim gibi: eventId ve içerik BİREBİR aynı (yeni UUID üretilmez).
                    send(topic, payload, true);
                }
            }
            awaitAcknowledgements();
            if (outcome == RunSummary.Outcome.COMPLETED && stats.pending() > 0 && !publisher.isConnected()) {
                outcome = RunSummary.Outcome.CONNECTION_LOST;
            }
        } finally {
            publisher.close();
        }

        double seconds = (nanoTime.getAsLong() - start) / 1_000_000_000d;
        return new RunSummary(outcome, seed, config.connection().serverUri(), config.devices(), config.count(),
                config.rate(), config.duplicateRate(), config.anomalyRate(), stats.uniqueSent(), stats.duplicateSent(),
                stats.acknowledged(), stats.failed(), stats.pending(), seconds, stats.firstFailure());
    }

    private void send(String topic, String payload, boolean duplicate) {
        pacer.awaitNextSlot();
        if (duplicate) {
            stats.recordDuplicateSent();
        } else {
            stats.recordUniqueSent();
        }
        publisher.publish(topic, payload).whenComplete((ok, error) -> {
            if (error == null) {
                stats.recordAcknowledged();
            } else {
                stats.recordFailed(error); // yeniden DENENMEZ
            }
        });
    }

    /** Havadaki mesajların onayını zaman sınırıyla bekler; bağlantı koptuysa beklemez. */
    private void awaitAcknowledgements() {
        long deadline = nanoTime.getAsLong() + config.drainTimeout().toNanos();
        while (stats.pending() > 0 && publisher.isConnected() && nanoTime.getAsLong() < deadline) {
            LockSupport.parkNanos(DRAIN_POLL_NANOS);
        }
    }
}
