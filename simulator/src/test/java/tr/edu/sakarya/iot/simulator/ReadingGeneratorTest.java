package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

class ReadingGeneratorTest {

    private static final DeviceCatalog CATALOG = DeviceCatalog.of(9);

    private static List<SensorReading> generate(ReadingGenerator generator, int count) {
        List<SensorReading> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(generator.next(CATALOG.at(i)));
        }
        return list;
    }

    /** Karşılaştırmada eventId ve zaman dışarıda bırakılır: seed'in belirlediği kısım budur. */
    private record Shape(String deviceId, SensorType type, double value, String unit) {
        static Shape of(SensorReading r) {
            return new Shape(r.deviceId(), r.sensorType(), r.value(), r.unit());
        }
    }

    // --- Seed kuralı (kayıpsızlık testinin bozulmaması için) ---

    @Test
    void ayniSeedAyniDegerleriAmaFarkliEventIdleriUretir() {
        List<SensorReading> birinci = generate(ReadingGenerator.create(123, 0.1), 500);
        List<SensorReading> ikinci = generate(ReadingGenerator.create(123, 0.1), 500);

        assertEquals(birinci.stream().map(Shape::of).toList(), ikinci.stream().map(Shape::of).toList(),
                "aynı seed aynı değerleri üretmeli");

        Set<UUID> ids = new HashSet<>();
        birinci.forEach(r -> ids.add(r.eventId()));
        ikinci.forEach(r -> ids.add(r.eventId()));
        assertEquals(1000, ids.size(), "iki çalıştırmada hiçbir eventId ortak olmamalı ve hepsi benzersiz olmalı");
    }

    @Test
    void eventIdYalnizcaEventIdKaynagindanGelirSeedEtkilemez() {
        UUID sabit = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        Clock clock = Clock.fixed(Instant.parse("2000-01-01T00:00:00Z"), ZoneOffset.UTC);

        SensorReading a = new ReadingGenerator(clock, new Random(1), () -> sabit, 0).next(CATALOG.at(0));
        SensorReading b = new ReadingGenerator(clock, new Random(999), () -> sabit, 0).next(CATALOG.at(0));

        assertEquals(sabit, a.eventId());
        assertEquals(sabit, b.eventId());
        assertNotEquals(a.value(), b.value(), "farklı seed farklı değer üretmeli");
    }

    @Test
    void farkliSeedFarkliDegerlerUretir() {
        List<Shape> a = generate(ReadingGenerator.create(1, 0), 50).stream().map(Shape::of).toList();
        List<Shape> b = generate(ReadingGenerator.create(2, 0), 50).stream().map(Shape::of).toList();

        assertNotEquals(a, b);
    }

    // --- Değer aralıkları ve anomali ---

    @Test
    void anomaliOrani0IkenDegerlerHepNormalAraliktadir() {
        for (SensorReading r : generate(ReadingGenerator.create(7, 0), 3000)) {
            SensorProfile p = SensorProfile.of(r.sensorType());
            assertTrue(r.value() >= p.normalMin() && r.value() <= p.normalMax(), r.toString());
        }
    }

    @Test
    void anomaliOrani1IkenDegerlerHepAnomaliAraliktadir() {
        for (SensorReading r : generate(ReadingGenerator.create(7, 1), 3000)) {
            SensorProfile p = SensorProfile.of(r.sensorType());
            assertTrue(r.value() >= p.anomalyMin() && r.value() <= p.anomalyMax(), r.toString());
            assertTrue(r.value() > p.normalMax(), "anomali normal aralığın DIŞINDA olmalı: " + r);
        }
    }

    @Test
    void anomaliOraniDegisinceNormalKalanOkumalarinDegeriAyniKalir() {
        // Her okumada tam iki sayı çekilir (anomali kararı, değer): akış hizalı kalır. Bu yüzden anomali oranını
        // değiştirmek, anomali OLMAYAN okumaların değerini değiştirmez; yalnızca anomali olanlar farklılaşır.
        List<SensorReading> oransiz = generate(ReadingGenerator.create(5, 0.0), 1000);
        List<SensorReading> oranli = generate(ReadingGenerator.create(5, 0.5), 1000);

        int normalKalan = 0;
        for (int i = 0; i < oranli.size(); i++) {
            SensorProfile p = SensorProfile.of(oranli.get(i).sensorType());
            if (oranli.get(i).value() <= p.normalMax()) {
                assertEquals(oransiz.get(i).value(), oranli.get(i).value(), "okuma #" + i);
                normalKalan++;
            }
        }
        assertTrue(normalKalan > 300, "yeterince normal okuma karşılaştırılmalı: " + normalKalan);
    }

    // --- Geçerlilik ---

    @Test
    void uretilenHerOkumaCommonDogrulayicisindanGecer() {
        ReadingJson json = new ReadingJson();
        for (SensorReading r : generate(ReadingGenerator.create(11, 0.3), 3000)) {
            var sonuc = json.parse(json.toJson(r));
            assertTrue(sonuc.isValid(), () -> r + " -> " + sonuc.errors());
            assertEquals(r, sonuc.reading());
        }
    }

    @Test
    void degerEnFazlaIkiOndalikIcerirVeBirimlerAsciiDir() {
        for (SensorReading r : generate(ReadingGenerator.create(3, 0.5), 1000)) {
            assertEquals(r.value(), Math.round(r.value() * 100.0) / 100.0);
            assertTrue(r.unit().chars().allMatch(c -> c < 128), "birim ASCII olmalı: " + r.unit());
        }
    }

    @Test
    void zamanUtcVeMilisaniyeyeKesilir() {
        Clock clock = Clock.fixed(Instant.parse("2000-01-01T00:00:00.123456789Z"), ZoneOffset.UTC);

        SensorReading r = new ReadingGenerator(clock, new Random(1), UUID::randomUUID, 0).next(CATALOG.at(0));

        assertEquals(Instant.parse("2000-01-01T00:00:00.123Z"), r.timestamp());
    }

    @Test
    void sensorTipineGoreDogruBirimVerilir() {
        ReadingGenerator g = ReadingGenerator.create(1, 0);

        assertEquals("C", g.next(new DeviceCatalog.Device("sensor-001", SensorType.TEMPERATURE)).unit());
        assertEquals("%", g.next(new DeviceCatalog.Device("sensor-002", SensorType.HUMIDITY)).unit());
        assertEquals("mm/s", g.next(new DeviceCatalog.Device("sensor-003", SensorType.VIBRATION)).unit());
    }
}
