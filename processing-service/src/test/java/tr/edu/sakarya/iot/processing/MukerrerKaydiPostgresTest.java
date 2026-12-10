package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;

/**
 * V5: gerçek PostgreSQL ile engellenen mükerrer kayıtları (duplicate_events) ve P13 düzeltmesi.
 *
 * <p>Yalnızca {@code U7_TEST_DB_NAME} verildiğinde çalışır (aksi halde Skipped); veritabanı adı {@code _test} ile bitmek
 * zorundadır. Her çalıştırma yeni konu, cihaz ve eventId kullanır; silme gerekmez.
 * Çalıştırma: {@code scripts/u8-api-testleri.ps1 -Testler Entegrasyon}.
 */
class MukerrerKaydiPostgresTest {

    private static final String ENV_NAME = "U7_TEST_DB_NAME";
    private static final String SKIP = "V5 veritabanı testi çalıştırılmadı: U7_TEST_DB_NAME verilmedi";
    private static final ReadingJson JSON = new ReadingJson();

    private final String run = UUID.randomUUID().toString().substring(0, 8);
    private final String topic = "v5-test-" + run;
    private final String device = "v5-" + run;
    private final Instant kafkaTime = Instant.parse("2000-01-01T00:00:05Z");

    private static ProcessingConfig.DbSettings settings() {
        String name = System.getenv(ENV_NAME);
        if (!name.endsWith("_test")) {
            throw new IllegalStateException(ENV_NAME + " '_test' ile bitmeli (gerçek veritabanına yazılmaz): " + name);
        }
        return new ProcessingConfig.DbSettings("localhost",
                Integer.parseInt(java.util.Objects.requireNonNull(System.getenv("U7_TEST_DB_PORT"), "U7_TEST_DB_PORT verilmedi")), name,
                System.getenv().getOrDefault("U7_TEST_DB_USER", "iot_processing"), System.getenv("U7_TEST_DB_PASSWORD"));
    }

    private SensorReading reading(UUID eventId) {
        return TestData.temperature(eventId, device, 25);
    }

    private InboundRecord at(long offset, Instant time, SensorReading r) {
        return new InboundRecord(topic, 0, offset, time, JSON.toJson(r).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Bu çalıştırmanın cihazına ait mükerrer kayıtları: "NEDEN:offset", yazılma sırasıyla. */
    private List<String> duplicates(Connection c) throws SQLException {
        List<String> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT cause, kafka_offset FROM duplicate_events WHERE device_id = ? ORDER BY id")) {
            ps.setString(1, device);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(rs.getString(1) + ":" + rs.getLong(2));
                }
            }
        }
        return result;
    }

    private static long count(Connection c, String sql, String param) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static Connection open(ProcessingConfig.DbSettings s) throws SQLException {
        return DriverManager.getConnection(s.jdbcUrl(), s.user(), s.password());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void tekrar_gonderim_yeniden_okuma_ve_yeniden_yaratilan_konu_ayrilir() throws Exception {
        ProcessingConfig.DbSettings s = settings();
        SensorReading r = reading(UUID.randomUUID());
        List<InboundRecord> batch = List.of(at(0, kafkaTime, r), at(1, kafkaTime, r));
        try (JdbcReadingStore store = new JdbcReadingStore(s); Connection watcher = open(s)) {
            store.verifySchema(ProcessingMain.REQUIRED_SCHEMA_VERSION);
            BatchProcessor processor = new BatchProcessor(store, new ProcessingStats(), Clock.systemUTC());

            processor.process(batch);
            assertEquals(List.of("TEKRAR_GONDERIM:1"), duplicates(watcher));

            processor.process(batch);   // offset kaydedilmeden yeniden okuma
            processor.process(batch);
            assertEquals(List.of("TEKRAR_GONDERIM:1", "YENIDEN_OKUMA:0"), duplicates(watcher),
                    "aynı Kafka konumu kaç kez işlenirse işlensin tek satır");

            processor.process(List.of(at(0, kafkaTime.plusSeconds(60), r)));   // konu yeniden yaratılmış: aynı konum
            assertEquals(List.of("TEKRAR_GONDERIM:1", "YENIDEN_OKUMA:0", "TEKRAR_GONDERIM:0"), duplicates(watcher));
            assertEquals(1, count(watcher, "SELECT count(*) FROM readings WHERE device_id = ?", device));
            System.out.println("V5-DB | tekrar gonderim, yeniden okuma, yeniden yaratilan konu: " + duplicates(watcher));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void v5_oncesi_satirin_mukerreri_bilinmiyor_olur() throws Exception {
        ProcessingConfig.DbSettings s = settings();
        SensorReading r = reading(UUID.randomUUID());
        try (JdbcReadingStore store = new JdbcReadingStore(s); Connection watcher = open(s)) {
            store.inTransaction(tx -> tx.ensureDevice(r));
            try (PreparedStatement ps = watcher.prepareStatement(   // eski satır: Kafka konumu yok
                    "INSERT INTO readings (event_id, device_id, value, measured_at) VALUES (?, ?, 25, now())")) {
                ps.setObject(1, r.eventId());
                ps.setString(2, device);
                ps.executeUpdate();
            }

            new BatchProcessor(store, new ProcessingStats(), Clock.systemUTC()).process(List.of(at(0, kafkaTime, r)));

            assertEquals(List.of("BILINMIYOR:0"), duplicates(watcher));
            System.out.println("V5-DB | V5 oncesi satirin mukerreri: " + duplicates(watcher));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void iki_islemci_ayni_anda_farkli_konumlardan_yazinca_her_mesaj_bir_satir_bir_mukerrer() throws Exception {
        ProcessingConfig.DbSettings s = settings();
        List<InboundRecord> first = new ArrayList<>();
        List<InboundRecord> second = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            SensorReading r = reading(UUID.randomUUID());
            first.add(at(i, kafkaTime, r));
            second.add(at(1000 + i, kafkaTime, r));
        }
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (JdbcReadingStore a = new JdbcReadingStore(s); JdbcReadingStore b = new JdbcReadingStore(s);
             Connection watcher = open(s)) {
            a.inTransaction(tx -> tx.ensureDevice(reading(UUID.randomUUID())));
            CyclicBarrier start = new CyclicBarrier(2);
            Future<?> one = pool.submit(() -> {
                start.await();
                new BatchProcessor(a, new ProcessingStats(), Clock.systemUTC()).process(first);
                return null;
            });
            Future<?> two = pool.submit(() -> {
                start.await();
                new BatchProcessor(b, new ProcessingStats(), Clock.systemUTC()).process(second);
                return null;
            });
            one.get(60, TimeUnit.SECONDS);
            two.get(60, TimeUnit.SECONDS);

            assertEquals(100, count(watcher, "SELECT count(*) FROM readings WHERE device_id = ?", device));
            assertEquals(100, count(watcher, "SELECT count(*) FROM duplicate_events WHERE device_id = ? "
                    + "AND cause = 'TEKRAR_GONDERIM'", device));
            System.out.println("V5-DB | eszamanli 100 mesaj, iki konum: 100 okuma, 100 TEKRAR_GONDERIM");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void reddedilen_mesaj_icin_p13_kayit_zamani_tekillige_katilir() throws Exception {
        ProcessingConfig.DbSettings s = settings();
        InboundRecord first = new InboundRecord(topic, 0, 5, kafkaTime, "{bozuk".getBytes());
        InboundRecord recreated = new InboundRecord(topic, 0, 5, kafkaTime.plusSeconds(60), "{bozuk".getBytes());
        try (JdbcReadingStore store = new JdbcReadingStore(s); Connection watcher = open(s)) {
            store.inTransaction(tx -> tx.insertRejected(first, "deneme"));
            store.inTransaction(tx -> tx.insertRejected(first, "deneme"));
            store.inTransaction(tx -> tx.insertRejected(recreated, "deneme"));

            assertEquals(2, count(watcher, "SELECT count(*) FROM rejected_messages WHERE topic = ?", topic));
            System.out.println("V5-DB | P13: ayni konum + ayni zaman 1 satir, farkli zaman 2. satir");
        }
    }
}
