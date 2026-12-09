package tr.edu.sakarya.iot.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.common.validation.ValidationResult;

/** JSON okuma ve şema doğrulaması: geçerli mesaj, her tür geçersiz mesaj ve gidiş-dönüş. */
class ReadingJsonTest {

    private final ReadingJson json = new ReadingJson();

    /** Geçerli bir mesaj; testler bundan tek bir alanı bozarak türetilir. */
    private static String mesaj(String eventId, String deviceId, String sensorType, String value, String unit,
                                String timestamp) {
        return "{\"eventId\":" + eventId + ",\"deviceId\":" + deviceId + ",\"sensorType\":" + sensorType
                + ",\"value\":" + value + ",\"unit\":" + unit + ",\"timestamp\":" + timestamp + "}";
    }

    private static String gecerli() {
        return mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", "23.4",
                "\"C\"", "\"2000-01-01T00:00:00Z\"");
    }

    private List<String> hatalar(String mesaj) {
        ValidationResult sonuc = json.parse(mesaj);
        assertFalse(sonuc.isValid(), "geçersiz sayılması beklenen mesaj kabul edildi: " + mesaj);
        return sonuc.errors();
    }

    private static boolean birHataIcerir(List<String> hatalar, String parca) {
        return hatalar.stream().anyMatch(h -> h.contains(parca));
    }

    // --- geçerli mesaj ---

    @Test
    void gecerliMesajOkunur() {
        ValidationResult sonuc = json.parse(gecerli());

        assertTrue(sonuc.isValid(), () -> "hatalar: " + sonuc.errors());
        SensorReading okuma = sonuc.reading();
        assertEquals(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"), okuma.eventId());
        assertEquals("sensor-001", okuma.deviceId());
        assertEquals(SensorType.TEMPERATURE, okuma.sensorType());
        assertEquals(23.4, okuma.value());
        assertEquals("C", okuma.unit());
        assertEquals(Instant.parse("2000-01-01T00:00:00Z"), okuma.timestamp());
    }

    @Test
    void yazipTekrarOkumakAyniDegeriVerir() {
        SensorReading ilk = json.parse(gecerli()).reading();

        SensorReading ikinci = json.parse(json.toJson(ilk)).reading();

        assertEquals(ilk, ikinci);
    }

    // --- eksik ve bilinmeyen alan ---

    @ParameterizedTest
    @ValueSource(strings = {"eventId", "deviceId", "sensorType", "value", "unit", "timestamp"})
    void eksikAlanReddedilir(String alan) {
        // gecerli() mesajından ilgili alanı çıkar
        String eksik = gecerli().replaceAll(",?\"" + alan + "\":(\"[^\"]*\"|[^,}]*)", "").replace("{,", "{");

        assertTrue(birHataIcerir(hatalar(eksik), "Eksik alan: " + alan), "hatalar: " + hatalar(eksik));
    }

    @Test
    void bilinmeyenAlanReddedilir() {
        String fazla = gecerli().replace("}", ",\"extra\":1}");

        assertTrue(birHataIcerir(hatalar(fazla), "Bilinmeyen alan: extra"));
    }

    // --- eventId ---

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "\"1-1-1-1-1\"", "\"\"", "123"})
    void gecersizEventIdReddedilir(String eventId) {
        String m = mesaj(eventId, "\"sensor-001\"", "\"TEMPERATURE\"", "23.4", "\"C\"", "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "eventId"));
    }

    // --- deviceId ---

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"a/b\"", "\"a+b\"", "\"a#b\"", "\"a b\"", "\"sensör\"", "5"})
    void gecersizDeviceIdReddedilir(String deviceId) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", deviceId, "\"TEMPERATURE\"", "23.4", "\"C\"",
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "deviceId"));
    }

    @Test
    void cokUzunDeviceIdReddedilir() {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"" + "a".repeat(65) + "\"", "\"TEMPERATURE\"",
                "23.4", "\"C\"", "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "deviceId"));
    }

    // --- sensorType ---

    @ParameterizedTest
    @ValueSource(strings = {"\"temperature\"", "\"PRESSURE\"", "\"\"", "1"})
    void gecersizSensorTipiReddedilir(String tip) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", tip, "23.4", "\"C\"",
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "sensorType"));
    }

    // --- value ---

    @ParameterizedTest
    @ValueSource(strings = {"\"23.4\"", "null", "true", "1e999", "{}"})
    void gecersizDegerReddedilir(String deger) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", deger, "\"C\"",
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "23", "23.4", "1.5e3"})
    void sayisalDegerlerKabulEdilir(String deger) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", deger, "\"C\"",
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(json.parse(m).isValid());
    }

    // --- unit ---

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"   \"", "\"0123456789abcdefg\"", "7"})
    void gecersizBirimReddedilir(String birim) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", "23.4", birim,
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "unit"));
    }

    // P11: kontrol karakterleri (JSON kaçışlarıyla yazılır; PostgreSQL NUL kabul etmez)

    @ParameterizedTest
    @ValueSource(strings = {"\"C\\u0000\"", "\"\\u0000\"", "\"C\\n\"", "\"C\\r\\nX\"", "\"\\u001b[0m\"", "\"\\u0085\"",
            "\"C\\u2028X\"", "\"C\\u2029X\"", "\"\\ud800\"", "\"a\\udc00b\""})
    void kontrolKarakteriIcerenBirimReddedilir(String birim) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", "23.4", birim,
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "unit"), hatalar(m).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"C\"", "\"%\"", "\"mm/s\"", "\"\\u00b0C\"", "\"\\ud83c\\udf21\""})
    void normalBirimlerKabulEdilir(String birim) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", "23.4", birim,
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(json.parse(m).isValid(), json.parse(m).errors().toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"a\\u0000b\"", "\"sensor-001\\n\"", "\"\\nsensor-001\"", "\"a\\tb\"", "\"a\\u2028b\""})
    void kontrolKarakteriIcerenDeviceIdReddedilir(String deviceId) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", deviceId, "\"TEMPERATURE\"", "23.4", "\"C\"",
                "\"2000-01-01T00:00:00Z\"");

        assertTrue(birHataIcerir(hatalar(m), "deviceId"), hatalar(m).toString());
    }

    @Test
    void birimHatasiMesajiBirimDegerini_yansitmaz() {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", "23.4",
                "\"SAHTE\\nSATIR\"", "\"2000-01-01T00:00:00Z\"");

        assertFalse(String.join("|", hatalar(m)).contains("SAHTE"));
    }

    // --- timestamp ---

    @ParameterizedTest
    @ValueSource(strings = {"\"2000-01-01T00:00:00\"", "\"2000-01-01T03:00:00+03:00\"", "\"dün\"", "\"2000-13-45T00:00:00Z\"",
            "\"\"", "946684800"})
    void gecersizZamanReddedilir(String zaman) {
        String m = mesaj("\"123e4567-e89b-12d3-a456-426614174000\"", "\"sensor-001\"", "\"TEMPERATURE\"", "23.4", "\"C\"",
                zaman);

        assertTrue(birHataIcerir(hatalar(m), "timestamp"));
    }

    // --- biçim: bozuk JSON ---

    @ParameterizedTest
    @ValueSource(strings = {"{", "", "   ", "[]", "\"metin\"", "42", "null", "{} fazlalık", "{\"a\":1,\"a\":2}"})
    void jsonOlmayanVeyaNesneOlmayanMesajReddedilir(String mesaj) {
        assertFalse(json.parse(mesaj).isValid(), "kabul edilmemeliydi: [" + mesaj + "]");
    }

    @Test
    void nullMesajReddedilir() {
        assertFalse(json.parse(null).isValid());
    }

    @Test
    void yinelenenAnahtarReddedilir() {
        // aynı anahtarın iki kez gelmesi belirsizliktir (hangisi geçerli?); sessizce son değer alınmaz
        String yinelenen = gecerli().replace("\"unit\":\"C\"", "\"unit\":\"C\",\"unit\":\"F\"");

        assertFalse(json.parse(yinelenen).isValid());
    }

    // --- birden fazla hata ---

    @Test
    void birdenFazlaHataBirlikteRaporlanir() {
        String m = mesaj("\"abc\"", "\"a/b\"", "\"PRESSURE\"", "\"x\"", "\"\"", "\"dün\"");

        List<String> hatalar = hatalar(m);

        assertEquals(6, hatalar.size(), "altı alanın her biri için bir hata beklenir: " + hatalar);
    }
}
