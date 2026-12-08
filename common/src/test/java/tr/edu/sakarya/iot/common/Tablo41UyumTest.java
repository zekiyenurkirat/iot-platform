package tr.edu.sakarya.iot.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.common.validation.ReadingValidator;

/**
 * Kodun 2. ara raporla (Tablo 4.1 ve Tablo 4.2) birebir aynı olduğunu kilitler.
 * Bu testlerden biri kırılırsa ya kod ya da rapor değişmiştir; ikisi birlikte güncellenmelidir.
 */
class Tablo41UyumTest {

    /** Tablo 4.1'deki alan adları ve sırası. */
    private static final List<String> TABLO_ALANLARI =
            List.of("eventId", "deviceId", "sensorType", "value", "unit", "timestamp");

    /** Tablo 4.1'deki türlerin Java karşılıkları: UUID (metin), metin, metin (üç değer), ondalıklı sayı, metin, ISO-8601 zaman. */
    private static final List<Class<?>> TABLO_TURLERI =
            List.of(UUID.class, String.class, SensorType.class, double.class, String.class, Instant.class);

    @Test
    void kayitAlanlariTablo41ileAyniAdSiraVeTurdedir() {
        RecordComponent[] bilesenler = SensorReading.class.getRecordComponents();

        List<String> adlar = new ArrayList<>();
        List<Class<?>> turler = new ArrayList<>();
        for (RecordComponent b : bilesenler) {
            adlar.add(b.getName());
            turler.add(b.getType());
        }
        assertEquals(TABLO_ALANLARI, adlar);
        assertEquals(TABLO_TURLERI, turler);
    }

    @Test
    void sensorTipleriTablo41ileAynidir() {
        List<String> degerler = Arrays.stream(SensorType.values()).map(Enum::name).toList();
        assertEquals(List.of("TEMPERATURE", "HUMIDITY", "VIBRATION"), degerler);
    }

    @Test
    void dogrulayicininKabulEttigiAlanlarTablo41ileAynidir() {
        assertEquals(TABLO_ALANLARI, ReadingValidator.FIELD_NAMES);
    }

    @Test
    void uretilenJsonunAlanSirasiTablo42OrnegiyleAynidir() {
        SensorReading okuma = new SensorReading(
                UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
                "sensor-001",
                SensorType.TEMPERATURE,
                23.4,
                "C",
                Instant.parse("2000-01-01T00:00:00Z"));

        String json = new ReadingJson().toJson(okuma);

        JsonNode dugum = JsonMapper.builder().build().readTree(json);
        List<String> jsonAlanlari = new ArrayList<>();
        dugum.propertyNames().forEach(jsonAlanlari::add);
        assertEquals(TABLO_ALANLARI, jsonAlanlari);
    }
}
