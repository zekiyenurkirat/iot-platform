package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.query.auth.TokenService;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * Gerçek PostgreSQL ile uçtan uca (U8): gerçek SQL, gerçek giriş (parola özeti veritabanının pgcrypto'su ile üretilir,
 * Spring'in BCrypt'i ile doğrulanır). Uygulama en az yetkili {@code iot_api} ile bağlanır; deneme verisi yönetici
 * bağlantısıyla yazılır. Veritabanı Testcontainers'ındır.
 */
@Tag("entegrasyon")
@SpringBootTest(properties = {
        "server.ssl.enabled=false",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class QueryApiPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private TokenService tokens;

    @Test
    void gercek_veritabaniyla_giris_okuma_alarm_ve_esik() throws Exception {
        // Deneme verisi yönetici bağlantısıyla yazılır; uygulama en az yetkili iot_api ile çalışır (yetkiler de sınanır)
        TestPostgres db = TestPostgres.get();
        jdbc = JdbcClient.create(new DriverManagerDataSource(db.jdbcUrl(TestPostgres.DATABASE), TestPostgres.ADMIN_USER,
                db.adminPassword()));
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

    /**
     * F10: alarm listesi alarmın OLUŞMA zamanına (alarms.created_at) göre süzülür; from dahil, to hariçtir.
     * Ölçüm zamanları bilerek aralığın dışındadır: süzme ölçüm zamanına bakarsa sonuç boş gelir ve test kalır.
     */
    @Test
    void alarm_listesi_olusma_zamanina_gore_suzulur_from_dahil_to_haric() throws Exception {
        TestPostgres db = TestPostgres.get();
        jdbc = JdbcClient.create(new DriverManagerDataSource(db.jdbcUrl(TestPostgres.DATABASE), TestPostgres.ADMIN_USER,
                db.adminPassword()));
        String device = "f10-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.sql("INSERT INTO devices (device_id, sensor_type, unit) VALUES (:d, 'TEMPERATURE', 'C')")
                .param("d", device).update();
        String from = "2000-02-01T10:00:00Z";
        String to = "2000-02-01T11:00:00Z";
        UUID before = alarm(device, "2000-02-01T09:59:59.999Z");
        UUID atFrom = alarm(device, from);
        UUID inside = alarm(device, "2000-02-01T10:30:00Z");
        UUID atTo = alarm(device, to);
        UUID after = alarm(device, "2000-02-01T11:00:00.001Z");

        String path = "/api/alarms?deviceId=" + device;
        assertAlarms(path + "&from=" + from + "&to=" + to, inside, atFrom);
        assertAlarms(path + "&from=" + from, after, atTo, inside, atFrom);
        assertAlarms(path + "&to=" + to, inside, atFrom, before);
    }

    /** Ölçüm zamanı sabit ve aralık dışında; alarmın oluşma zamanı parametreden gelir. */
    private UUID alarm(String device, String createdAt) {
        UUID eventId = insert(device, 90, "1999-01-01T00:00:00Z");
        jdbc.sql("INSERT INTO alarms (reading_id, message, created_at) "
                        + "SELECT id, 'deneme alarmi', :c FROM readings WHERE event_id = :e")
                .param("c", Instant.parse(createdAt).atOffset(ZoneOffset.UTC)).param("e", eventId).update();
        return eventId;
    }

    /** Beklenen alarmlar en yeniden eskiye; hem dönen kayıtlar hem totalItems denetlenir. */
    private void assertAlarms(String path, UUID... expected) throws Exception {
        JsonNode page = read(path, "Bearer " + tokens.issue("viewer", "VIEWER"));
        List<String> actual = new ArrayList<>();
        page.get("items").forEach(item -> actual.add(item.get("eventId").stringValue()));
        assertEquals(Arrays.stream(expected).map(UUID::toString).toList(), actual, path);
        assertEquals(expected.length, page.get("totalItems").longValue(), path);
    }

    /**
     * Log, eşiğin eski ve yeni değerini yazar. İkinci yarı: başka bir işlem eşiği değiştirip henüz COMMIT etmemişken
     * gelen güncelleme beklemeli ve "eski" olarak O işlemin yazdığı değeri loglamalıdır (kilitlenerek okuma).
     */
    @Test
    void esik_logu_eski_ve_yeni_degeri_yazar_es_zamanli_guncellemede_de(CapturedOutput output) throws Exception {
        TestPostgres db = TestPostgres.get();
        DriverManagerDataSource owner = new DriverManagerDataSource(db.jdbcUrl(TestPostgres.DATABASE),
                TestPostgres.ADMIN_USER, db.adminPassword());
        jdbc = JdbcClient.create(owner);
        String password = "Parola" + UUID.randomUUID().toString().replace("-", "");
        String admin = "u12b-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.sql("INSERT INTO users (username, password_hash, role) VALUES (:u, crypt(:p, gen_salt('bf', 10)), 'ADMIN')")
                .param("u", admin).param("p", password).update();
        String bearer = "Bearer " + json.readTree(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + admin + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").stringValue();
        double[] before = jdbc.sql("SELECT min_value, max_value FROM thresholds WHERE sensor_type = 'VIBRATION'")
                .query((rs, row) -> new double[] {rs.getDouble(1), rs.getDouble(2)}).single();
        try {
            jdbc.sql("UPDATE thresholds SET min_value = 1, max_value = 20 WHERE sensor_type = 'VIBRATION'").update();
            putVibration(bearer, "{\"minValue\":2,\"maxValue\":20.5}");
            assertTrue(output.getOut().contains("Eşik güncellendi: VIBRATION 1–20 → 2–20.5, kullanıcı=" + admin));

            CompletableFuture<Void> update;
            try (var other = owner.getConnection()) {
                other.setAutoCommit(false);
                try (var statement = other.createStatement()) {
                    statement.executeUpdate(
                            "UPDATE thresholds SET min_value = 3, max_value = 30 WHERE sensor_type = 'VIBRATION'");
                }
                update = CompletableFuture.runAsync(() -> {
                    try {
                        putVibration(bearer, "{\"minValue\":4,\"maxValue\":40}");
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                });
                awaitBlockedUpdate();
                assertFalse(update.isDone(), "diğer işlem bitmeden güncelleme tamamlanmamalı");
                other.commit();
            }
            update.get(10, java.util.concurrent.TimeUnit.SECONDS);

            assertTrue(output.getOut().contains("Eşik güncellendi: VIBRATION 3–30 → 4–40, kullanıcı=" + admin),
                    "eski değer, beklenen işlemin yazdığı değer olmalı");
        } finally {
            jdbc.sql("UPDATE thresholds SET min_value = :min, max_value = :max WHERE sensor_type = 'VIBRATION'")
                    .param("min", before[0]).param("max", before[1]).update();
        }
    }

    private void putVibration(String bearer, String body) throws Exception {
        mvc.perform(put("/api/thresholds/VIBRATION").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    /** Güncelleme veritabanında kilit bekleyene kadar (en çok 5 sn) bekler. */
    private void awaitBlockedUpdate() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            long waiting = jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' "
                    + "AND query LIKE 'UPDATE thresholds t %'").query(Long.class).single();
            if (waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("güncelleme kilit beklemedi");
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
