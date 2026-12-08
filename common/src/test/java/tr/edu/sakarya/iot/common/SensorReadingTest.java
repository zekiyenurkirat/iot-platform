package tr.edu.sakarya.iot.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/** SensorReading kaydının kendi değişmezlerini (null ve sonsuz değer yasağı) denetler. */
class SensorReadingTest {

    private static final UUID ID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final Instant ZAMAN = Instant.parse("2000-01-01T00:00:00Z");

    @Test
    void gecerliDegerlerleOlusturulur() {
        assertDoesNotThrow(() -> new SensorReading(ID, "sensor-001", SensorType.HUMIDITY, 55.0, "%", ZAMAN));
    }

    @Test
    void nullAlanReddedilir() {
        assertThrows(NullPointerException.class,
                () -> new SensorReading(null, "sensor-001", SensorType.HUMIDITY, 55.0, "%", ZAMAN));
        assertThrows(NullPointerException.class,
                () -> new SensorReading(ID, null, SensorType.HUMIDITY, 55.0, "%", ZAMAN));
        assertThrows(NullPointerException.class,
                () -> new SensorReading(ID, "sensor-001", null, 55.0, "%", ZAMAN));
        assertThrows(NullPointerException.class,
                () -> new SensorReading(ID, "sensor-001", SensorType.HUMIDITY, 55.0, null, ZAMAN));
        assertThrows(NullPointerException.class,
                () -> new SensorReading(ID, "sensor-001", SensorType.HUMIDITY, 55.0, "%", null));
    }

    @Test
    void sonlurOlmayanDegerReddedilir() {
        assertThrows(IllegalArgumentException.class,
                () -> new SensorReading(ID, "sensor-001", SensorType.VIBRATION, Double.NaN, "mm/s", ZAMAN));
        assertThrows(IllegalArgumentException.class,
                () -> new SensorReading(ID, "sensor-001", SensorType.VIBRATION, Double.POSITIVE_INFINITY, "mm/s", ZAMAN));
    }
}
