package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.query.alarmevent.AlarmEvent;
import tr.edu.sakarya.iot.query.alarmevent.AlarmEventRepository;
import tr.edu.sakarya.iot.query.auth.TokenService;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * Alarm olaylarının gruplanması SQL'de yapıldığı için sınır durumları gerçek PostgreSQL üzerinde, küçük veri
 * kümeleriyle sınanır. Veri yönetici bağlantısıyla yazılır; uygulama en az yetkili {@code iot_api} ile okur. Her test
 * kendi cihazlarını kullanır ve {@code deviceId} ile süzer: öteki testlerin verisi sonucu etkilemez.
 */
@Tag("entegrasyon")
@SpringBootTest(properties = {
        "server.ssl.enabled=false",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
@AutoConfigureMockMvc
class AlarmEventsPostgresTest {

    private static final Instant T0 = Instant.parse("2000-01-01T00:00:00Z");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private TokenService tokens;

    private JdbcClient jdbc;
    private String device;

    @BeforeEach
    void cihaz() {
        TestPostgres db = TestPostgres.get();
        jdbc = JdbcClient.create(new DriverManagerDataSource(db.jdbcUrl(TestPostgres.DATABASE), TestPostgres.ADMIN_USER,
                db.adminPassword()));
        device = newDevice();
    }

    @Test
    void tek_esik_disi_okuma_aktif_bir_olaydir() throws Exception {
        normal(device, 1, 25);
        alarm(device, 2, 70);

        JsonNode event = only(events(device));

        assertEquals("AKTIF", event.get("status").stringValue());
        assertNull(time(event, "endedAt"));
        assertEquals(at(2), time(event, "startedAt"));
        assertEquals(at(2), time(event, "lastSeenAt"));
        assertEquals(1, event.get("readingCount").longValue());
        assertEquals(70, event.get("minValue").doubleValue());
        assertEquals(70, event.get("maxValue").doubleValue());
        assertEquals("TEMPERATURE", event.get("sensorType").stringValue());
        assertEquals("C", event.get("unit").stringValue());
    }

    @Test
    void art_arda_okumalar_tek_olay_ve_ilk_esik_ici_okuma_temizler() throws Exception {
        alarm(device, 1, 70);
        alarm(device, 2, 79.5);
        alarm(device, 3, 61);
        normal(device, 4, 25);
        normal(device, 5, 26);

        JsonNode event = only(events(device));

        assertEquals("TEMIZLENDI", event.get("status").stringValue());
        assertEquals(at(1), time(event, "startedAt"));
        assertEquals(at(3), time(event, "lastSeenAt"));
        assertEquals(at(4), time(event, "endedAt"), "bitiş ilk eşik içi okumanın zamanıdır");
        assertEquals(3, event.get("readingCount").longValue());
        assertEquals(61, event.get("minValue").doubleValue());
        assertEquals(79.5, event.get("maxValue").doubleValue());
    }

    @Test
    void araya_giren_esik_ici_okuma_iki_ayri_olay_yapar() throws Exception {
        alarm(device, 1, 70);
        normal(device, 2, 25);
        alarm(device, 3, 71);
        alarm(device, 4, 72);

        List<JsonNode> list = events(device);

        assertEquals(2, list.size());
        assertEquals(at(3), time(list.get(0), "startedAt"), "en son başlayan önce");
        assertEquals("AKTIF", list.get(0).get("status").stringValue());
        assertEquals(2, list.get(0).get("readingCount").longValue());
        assertEquals("TEMIZLENDI", list.get(1).get("status").stringValue());
        assertEquals(at(2), time(list.get(1), "endedAt"));
    }

    @Test
    void gec_gelen_esik_ici_okuma_olayi_boler() throws Exception {
        alarm(device, 10, 70);
        alarm(device, 30, 71);
        assertEquals(1, events(device).size());

        normal(device, 20, 25); // sonradan işlendi, ölçüm zamanı arada

        List<JsonNode> list = events(device);
        assertEquals(2, list.size());
        assertEquals(at(20), time(list.get(1), "endedAt"));
    }

    @Test
    void sira_islenme_degil_olcum_zamanidir() throws Exception {
        alarm(device, 30, 73);
        normal(device, 40, 25);
        alarm(device, 10, 71); // gecikmeli eşik dışı okumalar: id'leri büyük, ölçüm zamanları küçük
        alarm(device, 20, 72);

        JsonNode event = only(events(device));

        assertEquals(at(10), time(event, "startedAt"));
        assertEquals(at(30), time(event, "lastSeenAt"));
        assertEquals(at(40), time(event, "endedAt"));
        assertEquals(3, event.get("readingCount").longValue());
    }

    @Test
    void ayni_olcum_zamaninda_kayit_sirasi_belirler() throws Exception {
        alarm(device, 1, 70);
        normal(device, 1, 25); // aynı an, sonra yazılan: olayı kapatır

        JsonNode event = only(events(device));

        assertEquals("TEMIZLENDI", event.get("status").stringValue());
        assertEquals(at(1), time(event, "endedAt"));
    }

    @Test
    void cihazlarin_okumalari_birbirini_bolmez() throws Exception {
        String other = newDevice();
        alarm(device, 1, 70);
        normal(other, 2, 25);
        alarm(other, 3, 75);
        alarm(device, 4, 71);

        assertEquals(2, only(events(device)).get("readingCount").longValue());
        assertEquals(1, only(events(other)).get("readingCount").longValue());
    }

    @Test
    void alt_sinirdan_ust_sinira_gecis_tek_olaydir_ve_iki_uc_deger_de_gorunur() throws Exception {
        alarm(device, 1, -5);
        alarm(device, 2, 80);

        JsonNode event = only(events(device));

        assertEquals(-5, event.get("minValue").doubleValue());
        assertEquals(80, event.get("maxValue").doubleValue());
        assertEquals(2, event.get("readingCount").longValue());
    }

    @Test
    void esik_disi_olma_alarm_kaydina_gore_belirlenir_guncel_esige_gore_degil() throws Exception {
        alarm(device, 1, 30);    // işlendiğinde eşik dışıydı (ör. üst eşik 28 idi): şimdiki 10-50 içinde olsa da sayılır
        reading(device, 2, 90);  // alarmı yok (işlendiğinde eşik içiydi): şimdiki eşiğin dışında olsa da olayı kapatır

        JsonNode event = only(events(device));

        assertEquals(1, event.get("readingCount").longValue());
        assertEquals(at(2), time(event, "endedAt"));
    }

    @Test
    void mukerrer_gonderim_olcum_sayisina_girmez() throws Exception {
        UUID eventId = alarm(device, 1, 70);
        int inserted = jdbc.sql("INSERT INTO readings (event_id, device_id, value, measured_at) VALUES (:e, :d, 70, :m) "
                        + "ON CONFLICT (event_id) DO NOTHING")
                .param("e", eventId).param("d", device).param("m", at(1).atOffset(ZoneOffset.UTC)).update();

        assertEquals(0, inserted);
        assertEquals(1, only(events(device)).get("readingCount").longValue());
    }

    @Test
    void alarmi_olmayan_ve_bilinmeyen_cihaz_bos_liste() throws Exception {
        normal(device, 1, 25);

        assertEquals(0, events(device).size());
        assertEquals(0, events("olmayan-cihaz").size());
    }

    @Test
    void durum_suzgeci_ve_sayfalama() throws Exception {
        for (int i = 0; i < 3; i++) {
            alarm(device, i * 10 + 1, 70 + i);
            normal(device, i * 10 + 2, 25);
        }
        alarm(device, 100, 75);

        assertEquals(1, page(device, "&status=AKTIF").get("totalItems").longValue());
        assertEquals(3, page(device, "&status=TEMIZLENDI").get("totalItems").longValue());

        JsonNode second = page(device, "&size=3&page=1");
        assertEquals(4, second.get("totalItems").longValue());
        assertEquals(1, second.get("items").size());
        assertEquals(at(1), time(second.get("items").get(0), "startedAt"), "en eski olay son sayfada");

        JsonNode beyond = page(device, "&size=3&page=5");
        assertEquals(4, beyond.get("totalItems").longValue(), "sayfa boş olsa da toplam doğru");
        assertEquals(0, beyond.get("items").size());
    }

    @Test
    void yalnizca_en_son_N_alarm_hesaba_girer() throws Exception {
        for (int i = 1; i <= 5; i++) {
            alarm(device, i, 60 + i);
        }
        TestPostgres db = TestPostgres.get();
        AlarmEventRepository limited = new AlarmEventRepository(JdbcClient.create(
                new DriverManagerDataSource(db.jdbcUrl(TestPostgres.DATABASE), "iot_api", db.apiPassword())), 3);

        AlarmEvent event = limited.find(device, null, 0, 20).items().get(0);

        assertEquals(3, event.readingCount(), "ilk iki alarm sınırın dışında");
        assertEquals(at(3), event.startedAt(), "sınıra denk gelen olayın başlangıcı kayar (belgelenen sınır)");
        assertEquals(63, event.minValue());
        assertEquals(5, only(events(device)).get("readingCount").longValue(), "varsayılan sınırda hepsi görünür");
    }

    private static Instant at(int second) {
        return T0.plusSeconds(second);
    }

    private static Instant time(JsonNode event, String field) {
        JsonNode value = event.get(field);
        return value == null || value.isNull() ? null : Instant.parse(value.stringValue());
    }

    private String newDevice() {
        String id = "ev-" + UUID.randomUUID().toString().substring(0, 12);
        jdbc.sql("INSERT INTO devices (device_id, sensor_type, unit) VALUES (:d, 'TEMPERATURE', 'C')")
                .param("d", id).update();
        return id;
    }

    private UUID reading(String id, int second, double value) {
        UUID eventId = UUID.randomUUID();
        jdbc.sql("INSERT INTO readings (event_id, device_id, value, measured_at) VALUES (:e, :d, :v, :m)")
                .param("e", eventId).param("d", id).param("v", value).param("m", at(second).atOffset(ZoneOffset.UTC))
                .update();
        return eventId;
    }

    private void normal(String id, int second, double value) {
        reading(id, second, value);
    }

    private UUID alarm(String id, int second, double value) {
        UUID eventId = reading(id, second, value);
        jdbc.sql("INSERT INTO alarms (reading_id, message) SELECT id, 'deneme' FROM readings WHERE event_id = :e")
                .param("e", eventId).update();
        return eventId;
    }

    private JsonNode page(String id, String extra) throws Exception {
        return json.readTree(mvc.perform(get("/api/alarm-events?deviceId=" + id + extra)
                        .header("Authorization", "Bearer " + tokens.issue("viewer", "VIEWER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private List<JsonNode> events(String id) throws Exception {
        List<JsonNode> list = new ArrayList<>();
        for (JsonNode item : page(id, "&size=100").get("items")) {
            list.add(item);
        }
        return list;
    }

    private static JsonNode only(List<JsonNode> list) {
        assertEquals(1, list.size(), "tek olay beklenir");
        return list.get(0);
    }
}
