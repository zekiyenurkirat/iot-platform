package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.json.ReadingJson;

class RecordDecoderTest {

    private final RecordDecoder decoder = new RecordDecoder();

    @Test
    void gecerli_mesaj_okumaya_cevrilir() {
        UUID id = UUID.randomUUID();
        byte[] body = new ReadingJson().toJson(TestData.temperature(id, "sensor-001", 21.5)).getBytes(StandardCharsets.UTF_8);

        RecordDecoder.Decoded d = decoder.decode(body);

        assertTrue(d.isValid());
        assertEquals(id, d.reading().eventId());
        assertEquals(21.5, d.reading().value());
    }

    @Test
    void bozuk_json_reddedilir_ve_istisna_firlatmaz() {
        RecordDecoder.Decoded d = decoder.decode("{bozuk".getBytes(StandardCharsets.UTF_8));

        assertFalse(d.isValid());
        assertFalse(d.reason().isBlank());
    }

    @Test
    void sema_hatasi_reddedilir() {
        RecordDecoder.Decoded d = decoder.decode("{\"eventId\":\"x\"}".getBytes(StandardCharsets.UTF_8));

        assertFalse(d.isValid());
    }

    @Test
    void bos_govde_reddedilir() {
        assertFalse(decoder.decode(null).isValid());
    }

    @Test
    void gecersiz_utf8_reddedilir() {
        RecordDecoder.Decoded d = decoder.decode(new byte[] {'{', (byte) 0xC3, (byte) 0x28, '}'});

        assertFalse(d.isValid());
        assertTrue(d.reason().contains("UTF-8"));
    }

    @Test
    void birimi_NUL_karakterli_mesaj_veritabanina_gitmeden_reddedilir() {
        String json = "{\"eventId\":\"123e4567-e89b-12d3-a456-426614174000\",\"deviceId\":\"sensor-007\","
                + "\"sensorType\":\"TEMPERATURE\",\"value\":20,\"unit\":\"C\\u0000\","
                + "\"timestamp\":\"2000-01-01T00:00:00Z\"}";

        RecordDecoder.Decoded d = decoder.decode(json.getBytes(StandardCharsets.UTF_8));

        assertFalse(d.isValid());
        assertTrue(d.reason().contains("unit"), d.reason());
    }

    @Test
    void ret_nedeni_satir_sonu_icermez() {
        RecordDecoder.Decoded d = decoder.decode("{\"a\":1}\n\r{\"b\":2}".getBytes(StandardCharsets.UTF_8));

        assertFalse(d.isValid());
        assertFalse(d.reason().contains("\n"));
        assertFalse(d.reason().contains("\r"));
    }
}
