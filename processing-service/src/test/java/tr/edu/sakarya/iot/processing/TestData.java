package tr.edu.sakarya.iot.processing;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/** Testlerde ortak yardımcılar. Sabit zamanlar test verisidir (gerçek tarih değil). */
final class TestData {

    static final Instant MEASURED = Instant.parse("2000-01-01T00:00:00Z");
    static final Instant KAFKA_TIME = Instant.parse("2000-01-01T00:00:05Z");
    private static final ReadingJson JSON = new ReadingJson();
    private static final String TOPIC = "sensor.readings";

    private TestData() {
    }

    static SensorReading reading(UUID eventId, String deviceId, SensorType type, double value) {
        String unit = switch (type) {
            case TEMPERATURE -> "C";
            case HUMIDITY -> "%";
            case VIBRATION -> "mm/s";
        };
        return new SensorReading(eventId, deviceId, type, value, unit, MEASURED);
    }

    /** Geçerli bir sıcaklık okuması (normal aralıkta). */
    static SensorReading temperature(UUID eventId, String deviceId, double value) {
        return reading(eventId, deviceId, SensorType.TEMPERATURE, value);
    }

    static InboundRecord record(long offset, SensorReading r) {
        return record(offset, KAFKA_TIME, r);
    }

    static InboundRecord record(long offset, Instant kafkaTime, SensorReading r) {
        return new InboundRecord(TOPIC, 0, offset, kafkaTime, JSON.toJson(r).getBytes(StandardCharsets.UTF_8));
    }

    static InboundRecord rawRecord(long offset, String body) {
        return new InboundRecord(TOPIC, 0, offset, KAFKA_TIME, body.getBytes(StandardCharsets.UTF_8));
    }

    /** Her instant() çağrısında 1 ms ilerleyen saat: "her satır kendi anını alır" testi için. */
    static final class TickingClock extends Clock {
        private final AtomicLong millis = new AtomicLong(Instant.parse("2000-01-01T00:00:10Z").toEpochMilli());

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis.getAndIncrement());
        }
    }
}
