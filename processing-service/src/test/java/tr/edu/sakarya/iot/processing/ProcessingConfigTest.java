package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProcessingConfigTest {

    private static Map<String, String> envWithPassword() {
        Map<String, String> env = new HashMap<>();
        env.put("DB_PASSWORD", "test-parolasi-1");
        env.put("DB_PORT", "5499");
        return env;
    }

    @Test
    void varsayilanlar_yerel_docker_yigina_uyar() {
        ProcessingConfig.ParseResult r = ProcessingConfig.fromEnv(envWithPassword());

        assertTrue(r.ok(), r.errors().toString());
        ProcessingConfig c = r.config();
        assertEquals("localhost", c.db().host());
        assertEquals(5499, c.db().port());
        assertEquals("iotdb", c.db().name());
        assertEquals("iot_processing", c.db().user());
        assertEquals("localhost:9092", c.kafkaBootstrapServers());
        assertEquals("sensor.readings", c.kafkaTopic());
        assertEquals("iot-processing", c.groupId());
        assertEquals("earliest", c.offsetReset());
        assertEquals(500, c.maxPollRecords());
        assertEquals("jdbc:postgresql://localhost:5499/iotdb", c.db().jdbcUrl());
    }

    @Test
    void parola_zorunludur_ve_hata_mesajinda_deger_yoktur() {
        ProcessingConfig.ParseResult r = ProcessingConfig.fromEnv(Map.of());

        assertFalse(r.ok());
        assertTrue(r.errors().stream().anyMatch(e -> e.contains("DB_PASSWORD")));
    }

    @Test
    void parola_toString_describe_ve_hedefte_gorunmez() {
        ProcessingConfig c = ProcessingConfig.fromEnv(envWithPassword()).config();

        assertFalse(c.db().toString().contains("test-parolasi-1"));
        assertFalse(c.toString().contains("test-parolasi-1"));
        assertFalse(c.describe().contains("test-parolasi-1"));
        assertFalse(c.db().target().contains("test-parolasi-1"));
        assertFalse(c.db().jdbcUrl().contains("test-parolasi-1"));
    }

    @Test
    void ortam_degiskenleri_varsayilanlarin_yerine_gecer() {
        Map<String, String> env = envWithPassword();
        env.put("DB_PORT", "5435");
        env.put("DB_HOST", "postgres");
        env.put("PROCESSING_OFFSET_RESET", "latest");
        env.put("PROCESSING_MAX_POLL_RECORDS", "50");

        ProcessingConfig c = ProcessingConfig.fromEnv(env).config();

        assertEquals(5435, c.db().port());
        assertEquals("postgres", c.db().host());
        assertEquals("latest", c.offsetReset());
        assertEquals(50, c.maxPollRecords());
    }

    @Test
    void gecersiz_degerler_hata_listesine_girer() {
        Map<String, String> env = envWithPassword();
        env.put("DB_PORT", "yok");
        env.put("DB_NAME", "iot;drop table x");
        env.put("PROCESSING_OFFSET_RESET", "none");
        env.put("PROCESSING_MAX_POLL_RECORDS", "0");
        env.put("PROCESSING_RETRY_INITIAL_MS", "5000");
        env.put("PROCESSING_RETRY_MAX_MS", "1000");

        ProcessingConfig.ParseResult r = ProcessingConfig.fromEnv(env);

        assertFalse(r.ok());
        String all = String.join("|", r.errors());
        assertTrue(all.contains("DB_PORT"), all);
        assertTrue(all.contains("DB_NAME"), all);
        assertTrue(all.contains("PROCESSING_OFFSET_RESET"), all);
        assertTrue(all.contains("PROCESSING_MAX_POLL_RECORDS"), all);
        assertTrue(all.contains("PROCESSING_RETRY_MAX_MS"), all);
    }

    @Test
    void bos_degisken_verilmemis_sayilir() {
        Map<String, String> env = envWithPassword();
        env.put("DB_PORT", "  ");

        assertFalse(ProcessingConfig.fromEnv(env).ok(), "boş port verilmemiş sayılır: varsayılan yoktur");
    }

    @Test
    void db_port_verilmezse_servis_baslamaz() {
        ProcessingConfig.ParseResult r = ProcessingConfig.fromEnv(Map.of("DB_PASSWORD", "test-parolasi-1"));

        assertFalse(r.ok());
        assertTrue(r.errors().stream().anyMatch(e -> e.contains("DB_PORT zorunlu")), r.errors().toString());
    }
}
