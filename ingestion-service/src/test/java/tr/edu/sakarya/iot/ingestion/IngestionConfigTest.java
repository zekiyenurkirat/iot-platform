package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.ingestion.IngestionConfig.ParseResult;

/** Ayarlar ortam değişkenlerinden okunur; parola hiçbir hata mesajına ya da özet metnine girmez. */
class IngestionConfigTest {

    private static ParseResult parse(String... keyValues) {
        Map<String, String> env = new HashMap<>();
        env.put("MQTT_PORT", "1883");   // zorunlu; testlerde açıkça verilir
        env.put("MQTT_USERNAME", "ingestion");
        env.put("MQTT_PASSWORD", "yalnizca-test");
        env.put("MQTT_CA_FILE", "src/test/resources/test-ca.pem");
        for (int i = 0; i < keyValues.length; i += 2) {
            env.put(keyValues[i], keyValues[i + 1]);
        }
        return IngestionConfig.fromEnv(env);
    }

    @Test
    void hicbir_degisken_yokken_varsayilanlar_kullanilir() {
        ParseResult r = parse();

        assertTrue(r.ok(), r.errors().toString());
        IngestionConfig c = r.config();
        assertEquals("ssl://localhost:1883", c.mqtt().serverUri());
        assertEquals("ingestion", c.mqtt().username());
        assertEquals("iot-ingestion-1", c.clientId());
        assertEquals("sensors/#", c.topicFilter());
        assertEquals("localhost:9092", c.kafkaBootstrapServers());
        assertEquals("sensor.readings", c.kafkaTopic());
        assertEquals(120_000, c.kafkaDeliveryTimeoutMs());
        assertEquals(4096, c.maxPayloadBytes());
        assertEquals(Duration.ofSeconds(10), c.statsInterval());
        assertEquals(Duration.ofSeconds(10), c.drainTimeout());
    }

    @Test
    void degiskenler_varsayilanlarin_yerine_gecer() {
        ParseResult r = parse("MQTT_HOST", "mosquitto", "MQTT_PORT", "8883", "MQTT_USERNAME", "alim",
                "MQTT_PASSWORD", "gizli-parola-123", "MQTT_CLIENT_ID", "baska-id", "KAFKA_BOOTSTRAP_SERVERS", "kafka:19092",
                "KAFKA_TOPIC", "smoke.readings", "KAFKA_DELIVERY_TIMEOUT_MS", "15000", "INGESTION_MAX_PAYLOAD_BYTES", "1024");

        assertTrue(r.ok(), r.errors().toString());
        IngestionConfig c = r.config();
        assertEquals("ssl://mosquitto:8883", c.mqtt().serverUri());
        assertEquals("alim", c.mqtt().username());
        assertEquals("baska-id", c.clientId());
        assertEquals("kafka:19092", c.kafkaBootstrapServers());
        assertEquals("smoke.readings", c.kafkaTopic());
        assertEquals(15_000, c.kafkaDeliveryTimeoutMs());
        assertEquals(1024, c.maxPayloadBytes());
    }

    @Test
    void bos_degisken_verilmemis_sayilir() {
        ParseResult r = parse("MQTT_HOST", "   ", "KAFKA_TOPIC", "");

        assertTrue(r.ok());
        assertEquals("localhost", r.config().mqtt().host());
        assertEquals("sensor.readings", r.config().kafkaTopic());
    }

    @Test
    void hatali_degerler_acik_mesajla_listelenir() {
        ParseResult r = parse("MQTT_PORT", "abc", "KAFKA_DELIVERY_TIMEOUT_MS", "10", "INGESTION_MAX_PAYLOAD_BYTES", "99999999",
                "KAFKA_TOPIC", "bosluk var");

        assertFalse(r.ok());
        String all = String.join("|", r.errors());
        assertTrue(all.contains("MQTT_PORT bir tam sayı olmalı"), all);
        assertTrue(all.contains("KAFKA_DELIVERY_TIMEOUT_MS 5000 ile 600000 arasında olmalı"), all);
        assertTrue(all.contains("INGESTION_MAX_PAYLOAD_BYTES"), all);
        assertTrue(all.contains("KAFKA_TOPIC yalnızca"), all);
        assertNull(r.config());
    }

    @Test
    void port_aralik_disindaysa_reddedilir() {
        assertFalse(parse("MQTT_PORT", "0").ok());
        assertFalse(parse("MQTT_PORT", "65536").ok());
        assertTrue(parse("MQTT_PORT", "65535").ok());
    }

    @Test
    void parola_kullanici_adi_olmadan_verilirse_reddedilir_ve_parola_mesaja_girmez() {
        ParseResult r = IngestionConfig.fromEnv(Map.of("MQTT_PORT", "8883", "MQTT_PASSWORD", "cok-gizli-parola-987",
                "MQTT_CA_FILE", "src/test/resources/test-ca.pem"));

        assertFalse(r.ok());
        assertTrue(String.join("|", r.errors()).contains("MQTT_USERNAME"));
        assertFalse(String.join("|", r.errors()).contains("cok-gizli-parola-987"), "parola hata mesajına yazılmamalı");
    }

    @Test
    void ozet_metin_parolayi_icermez() {
        IngestionConfig c = parse("MQTT_USERNAME", "alim", "MQTT_PASSWORD", "cok-gizli-parola-987").config();

        String described = c.describe();

        assertFalse(described.contains("cok-gizli-parola-987"), described);
        assertFalse(c.toString().contains("cok-gizli-parola-987"), "record toString de parolayı göstermemeli");
        assertTrue(described.contains("kullanıcı=alim"));
    }

    @Test
    void hatali_degerde_parola_hata_listesine_yine_girmez() {
        ParseResult r = parse("MQTT_USERNAME", "alim", "MQTT_PASSWORD", "cok-gizli-parola-987", "MQTT_PORT", "x");

        assertFalse(String.join("|", r.errors()).contains("cok-gizli-parola-987"));
    }

    @Test
    void mqtt_port_verilmezse_servis_baslamaz() {
        ParseResult r = IngestionConfig.fromEnv(Map.of());

        assertFalse(r.ok());
        assertTrue(r.errors().stream().anyMatch(e -> e.contains("MQTT_PORT zorunlu")), r.errors().toString());
    }

    @Test
    void kimlik_ya_da_ca_eksikse_servis_baslamaz() {
        assertFalse(IngestionConfig.fromEnv(Map.of("MQTT_PORT", "8883")).ok());
        ParseResult noCa = IngestionConfig.fromEnv(Map.of("MQTT_PORT", "8883", "MQTT_USERNAME", "ingestion",
                "MQTT_PASSWORD", "x"));
        assertTrue(String.join("|", noCa.errors()).contains("MQTT_CA_FILE zorunlu"), noCa.errors().toString());
        ParseResult badCa = IngestionConfig.fromEnv(Map.of("MQTT_PORT", "8883", "MQTT_USERNAME", "ingestion",
                "MQTT_PASSWORD", "x", "MQTT_CA_FILE", "pom.xml"));
        assertTrue(String.join("|", badCa.errors()).contains("CA dosyası"), badCa.errors().toString());
    }
}
