package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gerçek PostgreSQL ile uçtan uca (U8): gerçek SQL, gerçek giriş (parola özeti veritabanının pgcrypto'su ile üretilir,
 * Spring'in BCrypt'i ile doğrulanır). Yalnızca {@code U8_TEST_DB_NAME} verildiğinde çalışır (aksi halde Skipped);
 * veritabanı adı {@code _test} ile bitmek zorundadır. Her çalıştırma yeni kullanıcı, cihaz ve okuma adları kullanır.
 * Çalıştırma: {@code scripts/u8-api-testleri.ps1 -Testler Entegrasyon}.
 */
@SpringBootTest(properties = {
        // Yedek değerler yalnızca test atlanırken bağlamın yüklenebilmesi içindir (port 1: bağlanılacak bir şey yok)
        "spring.datasource.url=jdbc:postgresql://localhost:${U8_TEST_DB_PORT:1}/${U8_TEST_DB_NAME:yok_test}",
        "spring.datasource.username=${U8_TEST_DB_USER:iot_api}",
        "spring.datasource.password=${U8_TEST_DB_PASSWORD}",
        "server.ssl.enabled=false",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
class QueryApiPostgresTest {

    private static final String ENV = "U8_TEST_DB_NAME";
    private static final String SKIP = "Gerçek veritabanı testi çalıştırılmadı: U8_TEST_DB_NAME verilmedi";

    @Autowired
    private MockMvc mvc;
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private Environment environment;

    @Test
    @EnabledIfEnvironmentVariable(named = ENV, matches = ".+", disabledReason = SKIP)
    void gercek_veritabaniyla_giris_okuma_alarm_ve_esik() throws Exception {
        String database = environment.getProperty(ENV);
        if (database == null || !database.endsWith("_test")) {
            throw new IllegalStateException(ENV + " '_test' ile bitmeli (gerçek veritabanına yazılmaz): " + database);
        }
        // Deneme verisi yönetici bağlantısıyla yazılır; uygulama en az yetkili iot_api ile çalışır (yetkiler de sınanır)
        jdbc = JdbcClient.create(new DriverManagerDataSource(environment.getProperty("spring.datasource.url"),
                environment.getRequiredProperty("U8_TEST_DB_ADMIN_USER"),
                environment.getRequiredProperty("U8_TEST_DB_ADMIN_PASSWORD")));
        String run = UUID.randomUUID().toString().substring(0, 8);
        String password = "Parola" + UUID.randomUUID().toString().replace("-", "");
        String admin = "u8-admin-" + run;
        String device = "u8-" + run;
        // Özet veritabanında pgcrypto ile üretilir (V3 göçündekiyle aynı yöntem)
        jdbc.sql("INSERT INTO users (username, password_hash, role) VALUES (:u, crypt(:p, gen_salt('bf', 10)), 'ADMIN')")
                .param("u", admin).param("p", password).update();
        jdbc.sql("INSERT INTO devices (device_id, sensor_type, unit) VALUES (:d, 'TEMPERATURE', 'C')")
                .param("d", device).update();
        UUID first = insert(device, 90, "2000-01-01T00:10:00Z");    // ölçüm zamanı ortada
        UUID newest = insert(device, 21, "2000-01-01T00:30:00Z");   // en son ÖLÇÜLEN
        UUID last = insert(device, 22, "2000-01-01T00:20:00Z");     // en son KAYDEDİLEN
        jdbc.sql("INSERT INTO alarms (reading_id, message) SELECT id, 'deneme alarmi' FROM readings WHERE event_id = :e")
                .param("e", first).update();

        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + admin + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + json.readTree(body).get("token").stringValue();

        assertEquals(newest.toString(), read("/api/devices/" + device + "/latest", bearer).get("eventId").stringValue(),
                "cihazın son değeri ölçüm zamanına göre");
        assertEquals(last.toString(), read("/api/readings?deviceId=" + device + "&limit=1", bearer).get(0)
                .get("eventId").stringValue(), "son kaydedilen okuma id'ye göre");
        JsonNode page = read("/api/devices/" + device + "/readings?size=2", bearer);
        assertEquals(3, page.get("totalItems").longValue());
        assertEquals(newest.toString(), page.get("items").get(0).get("eventId").stringValue());
        assertEquals(last.toString(), page.get("items").get(1).get("eventId").stringValue());
        JsonNode alarms = read("/api/alarms?deviceId=" + device, bearer);
        assertEquals(1, alarms.get("totalItems").longValue());
        assertEquals(first.toString(), alarms.get("items").get(0).get("eventId").stringValue());
        assertEquals(true, read("/api/devices", bearer).toString().contains(device));

        // V5: engellenen mükerrerler, sayılar ve reddedilenler (gerçek SQL)
        JsonNode before = read("/api/stats", bearer);
        String topic = "u8-" + run;
        for (String cause : new String[] {"TEKRAR_GONDERIM", "YENIDEN_OKUMA"}) {
            jdbc.sql("INSERT INTO duplicate_events (event_id, device_id, cause, topic, kafka_partition, kafka_offset, "
                            + "kafka_timestamp) VALUES (:e, :d, :c, :t, 0, :o, now())")
                    .param("e", first).param("d", device).param("c", cause).param("t", topic)
                    .param("o", cause.length()).update();
        }
        jdbc.sql("INSERT INTO rejected_messages (topic, kafka_partition, kafka_offset, reason, payload, kafka_timestamp) "
                        + "VALUES (:t, 0, 1, 'deneme nedeni', '{bozuk', now())")
                .param("t", topic).update();
        JsonNode duplicates = read("/api/duplicates?deviceId=" + device, bearer);
        assertEquals(1, duplicates.get("totalItems").longValue(), "varsayılan yalnızca TEKRAR_GONDERIM");
        assertEquals("TEKRAR_GONDERIM", duplicates.get("items").get(0).get("cause").stringValue());
        assertEquals(90, duplicates.get("items").get(0).get("value").doubleValue(), "asıl okumanın değeri");
        assertEquals(2, read("/api/duplicates?cause=HEPSI&deviceId=" + device, bearer).get("totalItems").longValue());
        JsonNode after = read("/api/stats", bearer);
        assertEquals(before.get("blockedDuplicates").longValue() + 1, after.get("blockedDuplicates").longValue());
        assertEquals(before.get("duplicatesByCause").get("YENIDEN_OKUMA").longValue() + 1,
                after.get("duplicatesByCause").get("YENIDEN_OKUMA").longValue());
        assertEquals(before.get("rejectedByProcessingService").longValue() + 1,
                after.get("rejectedByProcessingService").longValue());
        JsonNode rejected = read("/api/rejected-messages?size=1", bearer).get("items").get(0);
        assertEquals(topic, rejected.get("topic").stringValue());
        assertEquals("deneme nedeni", rejected.get("reason").stringValue());

        JsonNode thresholds = read("/api/thresholds", bearer);
        assertEquals(3, thresholds.size());
        // Mevcut değerleri geri yazar: davranış değişmez
        JsonNode temperature = null;
        for (JsonNode t : thresholds) {
            if (t.get("sensorType").stringValue().equals("TEMPERATURE")) {
                temperature = t;
            }
        }
        mvc.perform(put("/api/thresholds/TEMPERATURE").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"minValue\":" + temperature.get("minValue").doubleValue() + ",\"maxValue\":"
                                + temperature.get("maxValue").doubleValue() + "}"))
                .andExpect(status().isOk());
        System.out.println("U8-DB | giris (pgcrypto ozeti + Spring BCrypt), son deger, son kaydedilen, sayfa, alarm, mukerrer, sayilar, ret, esik: tamam");
    }

    private JsonNode read(String path, String bearer) throws Exception {
        return json.readTree(mvc.perform(get(path).header("Authorization", bearer)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private UUID insert(String device, double value, String measuredAt) {
        UUID eventId = UUID.randomUUID();
        jdbc.sql("INSERT INTO readings (event_id, device_id, value, measured_at) VALUES (:e, :d, :v, :m)")
                .param("e", eventId).param("d", device).param("v", value)
                .param("m", Instant.parse(measuredAt).atOffset(ZoneOffset.UTC))
                .update();
        return eventId;
    }
}
