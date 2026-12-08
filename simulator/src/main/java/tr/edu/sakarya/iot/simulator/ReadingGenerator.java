package tr.edu.sakarya.iot.simulator;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import tr.edu.sakarya.iot.common.model.SensorReading;

/**
 * Bir cihaz için yeni bir {@link SensorReading} üretir.
 *
 * <p><b>Seed kuralı:</b> {@code random} (dolayısıyla seed) yalnızca DEĞERİ ve anomali kararını belirler.
 * {@code eventId} ayrı bir kaynaktan gelir ({@link #create}: her zaman {@code UUID.randomUUID()}); aksi halde aynı
 * seed ile iki çalıştırma aynı eventId'leri üretir ve ikinci çalıştırmanın tüm mesajları veritabanında mükerrer
 * sayılırdı (kayıpsızlık testi bozulurdu).
 */
public final class ReadingGenerator {

    private final Clock clock;
    private final Random random;
    private final Supplier<UUID> eventIds;
    private final double anomalyRate;

    public ReadingGenerator(Clock clock, Random random, Supplier<UUID> eventIds, double anomalyRate) {
        this.clock = clock;
        this.random = random;
        this.eventIds = eventIds;
        this.anomalyRate = anomalyRate;
    }

    /** Üretimdeki kurulum: değerler seed'den, eventId her zaman rastgele UUID, zaman UTC. */
    public static ReadingGenerator create(long seed, double anomalyRate) {
        return new ReadingGenerator(Clock.systemUTC(), new Random(seed), UUID::randomUUID, anomalyRate);
    }

    public SensorReading next(DeviceCatalog.Device device) {
        SensorProfile profile = SensorProfile.of(device.sensorType());
        // Her okumada tam iki rastgele sayı çekilir (anomali kararı, değer): akış anomali oranından bağımsız hizalı kalır.
        boolean anomaly = random.nextDouble() < anomalyRate;
        double min = anomaly ? profile.anomalyMin() : profile.normalMin();
        double max = anomaly ? profile.anomalyMax() : profile.normalMax();
        double value = Math.round((min + random.nextDouble() * (max - min)) * 100.0) / 100.0;
        return new SensorReading(
                eventIds.get(),
                device.deviceId(),
                device.sensorType(),
                value,
                profile.unit(),
                clock.instant().truncatedTo(ChronoUnit.MILLIS));
    }
}
