package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tr.edu.sakarya.iot.ingestion.TestSupport.bytes;
import static tr.edu.sakarya.iot.ingestion.TestSupport.topic;
import static tr.edu.sakarya.iot.ingestion.TestSupport.validJson;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.ingestion.InboundValidator.Accepted;
import tr.edu.sakarya.iot.ingestion.InboundValidator.Decision;
import tr.edu.sakarya.iot.ingestion.InboundValidator.Rejected;

/** Kabul/ret kararı: boyut, UTF-8, konu biçimi, şema ve konu-gövde tutarlılığı. */
class InboundValidatorTest {

    private final InboundValidator validator = new InboundValidator(4096);

    private static List<String> reasons(Decision d) {
        return assertInstanceOf(Rejected.class, d).reasons();
    }

    @Test
    void gecerli_mesaj_kabul_edilir_anahtar_deviceId_deger_alindigi_gibi() {
        String json = validJson("sensor-001", SensorType.TEMPERATURE);

        Accepted accepted = assertInstanceOf(Accepted.class,
                validator.decide(topic("sensor-001", SensorType.TEMPERATURE), bytes(json)));

        assertEquals("sensor-001", accepted.key());
        assertEquals(json, accepted.value(), "doğrulanan metin değiştirilmeden Kafka'ya gitmeli");
    }

    @Test
    void bozuk_json_reddedilir() {
        List<String> r = reasons(validator.decide(topic("sensor-001", SensorType.TEMPERATURE), bytes("{yarim")));

        assertTrue(r.get(0).startsWith("Geçersiz JSON"), r.toString());
    }

    @Test
    void bilinmeyen_alan_reddedilir() {
        String json = validJson("sensor-001", SensorType.TEMPERATURE).replace("}", ",\"ekstra\":1}");

        List<String> r = reasons(validator.decide(topic("sensor-001", SensorType.TEMPERATURE), bytes(json)));

        assertTrue(r.stream().anyMatch(x -> x.contains("Bilinmeyen alan: ekstra")), r.toString());
    }

    @Test
    void sinir_tam_4096_bayt_ise_boyut_nedeniyle_reddedilmez() {
        InboundValidator small = new InboundValidator(300);
        byte[] exactly = new byte[300];

        List<String> r = reasons(small.decide(topic("sensor-001", SensorType.TEMPERATURE), exactly));

        assertTrue(r.stream().noneMatch(x -> x.contains("en fazla")), "tam sınırdaki mesaj boyuttan reddedilmemeli: " + r);
    }

    @Test
    void sinirdan_1_bayt_fazla_ise_boyut_nedeniyle_reddedilir_ve_ayristirilmaz() {
        InboundValidator small = new InboundValidator(300);

        List<String> r = reasons(small.decide(topic("sensor-001", SensorType.TEMPERATURE), new byte[301]));

        assertEquals(1, r.size(), "boyut reddinde başka neden aranmamalı (ayrıştırılmadı)");
        assertTrue(r.get(0).contains("en fazla 300 bayt") && r.get(0).contains("gelen: 301"), r.get(0));
    }

    @Test
    void varsayilan_sinir_4096_dir() {
        assertEquals(4096, IngestionConfig.DEFAULT_MAX_PAYLOAD_BYTES);
        List<String> r = reasons(validator.decide(topic("sensor-001", SensorType.TEMPERATURE), new byte[4097]));
        assertTrue(r.get(0).contains("4096"), r.get(0));
    }

    @Test
    void gecersiz_utf8_reddedilir() {
        byte[] bad = {(byte) 0xC3, (byte) 0x28};   // geçersiz UTF-8 dizisi

        List<String> r = reasons(validator.decide(topic("sensor-001", SensorType.TEMPERATURE), bad));

        assertEquals(List.of("payload geçerli UTF-8 değil"), r);
    }

    @Test
    void bos_mesaj_reddedilir() {
        reasons(validator.decide(topic("sensor-001", SensorType.TEMPERATURE), new byte[0]));
    }

    @Test
    void konu_bicimi_yanlissa_reddedilir() {
        String json = validJson("sensor-001", SensorType.TEMPERATURE);
        for (String badTopic : List.of("sensors/sensor-001", "other/sensor-001/TEMPERATURE",
                "sensors/sensor-001/TEMPERATURE/fazla", "sensors//TEMPERATURE", "sensors/sensor-001/", "sensors")) {
            List<String> r = reasons(validator.decide(badTopic, bytes(json)));
            assertTrue(r.stream().anyMatch(x -> x.contains("sensors/{deviceId}/{sensorType}")), badTopic + " -> " + r);
        }
    }

    @Test
    void konudaki_deviceId_govdedekiyle_uyusmazsa_reddedilir() {
        List<String> r = reasons(validator.decide(topic("sensor-999", SensorType.TEMPERATURE),
                bytes(validJson("sensor-001", SensorType.TEMPERATURE))));

        assertTrue(r.stream().anyMatch(x -> x.contains("deviceId") && x.contains("uyuşmuyor")), r.toString());
    }

    @Test
    void konudaki_sensorType_govdedekiyle_uyusmazsa_reddedilir() {
        List<String> r = reasons(validator.decide(topic("sensor-001", SensorType.HUMIDITY),
                bytes(validJson("sensor-001", SensorType.TEMPERATURE))));

        assertTrue(r.stream().anyMatch(x -> x.contains("sensorType") && x.contains("uyuşmuyor")), r.toString());
    }

    @Test
    void birden_fazla_sorun_hepsi_listelenir() {
        List<String> r = reasons(validator.decide("yanlis/konu", bytes("{bozuk")));

        assertTrue(r.size() >= 2, "konu ve gövde sorunu birlikte raporlanmalı: " + r);
    }

    @Test
    void konudaki_kontrol_karakterleri_neden_metnine_oldugu_gibi_girmez() {
        String evilDevice = "sensor-001\nSAHTE";
        List<String> r = reasons(validator.decide("sensors/" + evilDevice + "/TEMPERATURE",
                bytes(validJson("sensor-001", SensorType.TEMPERATURE))));

        assertTrue(r.stream().noneMatch(x -> x.contains("\n")), r.toString());
    }

    @Test
    void turkce_karakterli_gecerli_mesaj_bayt_sayimi_UTF8_ile_yapilir() {
        InboundValidator tiny = new InboundValidator(64);
        String longText = "ş".repeat(40);   // 40 karakter = 80 bayt

        List<String> r = reasons(tiny.decide(topic("sensor-001", SensorType.TEMPERATURE),
                longText.getBytes(StandardCharsets.UTF_8)));

        assertTrue(r.get(0).contains("gelen: 80 bayt"), r.get(0));
    }

    @Test
    void sinir_sifir_ya_da_negatifse_olusturulamaz() {
        assertThrows(IllegalArgumentException.class, () -> new InboundValidator(0));
    }
}
