package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * U7 T-D2: gerçek PostgreSQL ile EŞZAMANLI mükerrer yazma (ve P13'ün JDBC tarafı).
 *
 * <p>Yalnızca {@code U7_TEST_DB_NAME} ortam değişkeni verildiğinde çalışır; verilmezse Maven çıktısında "Skipped"
 * görünür (testler geçmiş SAYILMAZ). Veritabanı adı {@code _test} ile bitmek zorundadır: gerçek veritabanına yazılmasın.
 * Şema Flyway göçleriyle kurulmuş olmalıdır. Her çalıştırma yeni eventId ve cihaz adları kullanır; silme gerekmez.
 *
 * <p>Çalıştırma: {@code scripts/u7-on-testler.ps1 -Testler TD2} (parolayı yalnızca Maven sürecine verir).
 * U10'da Testcontainers'a taşınacaktır.
 */
class PostgresEszamanlilikTest {

    private static final String ENV_NAME = "U7_TEST_DB_NAME";
    private static final String SKIP = "T-D2 çalıştırılmadı: U7_TEST_DB_NAME verilmedi (scripts/u7-on-testler.ps1 -Testler TD2)";
    private static final int MESSAGE_COUNT = 500;

    private static ProcessingConfig.DbSettings settings() {
        String name = System.getenv(ENV_NAME);
        if (!name.endsWith("_test")) {
            throw new IllegalStateException(ENV_NAME + " '_test' ile bitmeli (gerçek veritabanına yazılmaz): " + name);
        }
        String password = System.getenv("U7_TEST_DB_PASSWORD");
        if (password == null) {
            throw new IllegalStateException("U7_TEST_DB_PASSWORD verilmedi");
        }
        int port = Integer.parseInt(java.util.Objects.requireNonNull(System.getenv("U7_TEST_DB_PORT"), "U7_TEST_DB_PORT verilmedi"));
        String user = System.getenv().getOrDefault("U7_TEST_DB_USER", "iot_processing");
        return new ProcessingConfig.DbSettings("localhost", port, name, user, password);
    }

    private static Connection open(ProcessingConfig.DbSettings s) throws SQLException {
        return DriverManager.getConnection(s.jdbcUrl(), s.user(), s.password());
    }

    private static long count(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static String runId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("beklenen işaret gelmedi");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void ayni_event_id_ayni_anda_yazilinca_ikinci_baglanti_bekler_ve_satir_eklemez() throws Exception {
        ProcessingConfig.DbSettings s = settings();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (JdbcReadingStore a = new JdbcReadingStore(s); JdbcReadingStore b = new JdbcReadingStore(s);
             Connection watcher = open(s)) {
            a.verifySchema(ProcessingMain.REQUIRED_SCHEMA_VERSION);
            SensorReading r = TestData.temperature(UUID.randomUUID(), "u7-" + runId(), 72.5);
            a.inTransaction(tx -> tx.ensureDevice(r));   // cihaz önceden kayıtlı: yarış yalnızca okuma satırında olsun

            CountDownLatch aInserted = new CountDownLatch(1);
            CountDownLatch releaseA = new CountDownLatch(1);
            Future<OptionalLong> first = pool.submit(() -> a.inTransaction(tx -> {
                OptionalLong id = tx.insertReading(r, TestData.record(0, r), Instant.now());
                aInserted.countDown();
                await(releaseA);          // COMMIT'i bilerek geciktir
                return id;
            }));
            await(aInserted);
            Future<OptionalLong> second = pool.submit(
                    () -> b.inTransaction(tx -> tx.insertReading(r, TestData.record(1, r), Instant.now())));

            // İkinci bağlantı gerçekten birincinin COMMIT'ini bekliyor mu? PostgreSQL'in kendi görünümünden bakılır.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            long waiting = 0;
            while (waiting == 0 && System.nanoTime() < deadline) {
                waiting = count(watcher, "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                        + "AND wait_event_type = 'Lock' AND query LIKE 'INSERT INTO readings%'");
                Thread.sleep(50);
            }
            assertEquals(1, waiting, "ikinci INSERT kilitte beklemeli (eşzamanlılık gerçek)");
            assertFalse(second.isDone(), "birinci COMMIT etmeden ikinci sonuç alamaz");

            releaseA.countDown();
            assertTrue(first.get(30, TimeUnit.SECONDS).isPresent(), "birinci satırı ekledi");
            assertTrue(second.get(30, TimeUnit.SECONDS).isEmpty(), "ikinci satır eklemedi (ON CONFLICT DO NOTHING)");
            assertEquals(1, count(watcher, "SELECT count(*) FROM readings WHERE event_id = ?", r.eventId()));
            System.out.println("T-D2 | tek eventId: ikinci INSERT kilitte bekledi, COMMIT sonrası 0 satır ekledi; satır = 1");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void iki_islemci_ayni_mesajlari_ayni_anda_isleyince_her_mesaj_bir_kez_yazilir() throws Exception {
        concurrentBatches(false);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void ters_sirada_ayni_anda_islenince_kilitlenme_olsa_da_sonuc_degismez() throws Exception {
        concurrentBatches(true);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ENV_NAME, matches = ".+", disabledReason = SKIP)
    void ayni_reddedilen_mesaj_ikinci_kez_eklenmez_ve_bu_bildirilir() throws Exception {
        ProcessingConfig.DbSettings s = settings();
        try (JdbcReadingStore store = new JdbcReadingStore(s); Connection watcher = open(s)) {
            InboundRecord record = new InboundRecord("u7-test-" + runId(), 0, 0, Instant.now(), "{bozuk".getBytes());

            boolean first = store.inTransaction(tx -> tx.insertRejected(record, "deneme"));
            boolean second = store.inTransaction(tx -> tx.insertRejected(record, "deneme"));

            assertTrue(first, "ilk ekleme: satır etkilendi");
            assertFalse(second, "aynı konum: ON CONFLICT, 0 satır");
            assertEquals(1, count(watcher, "SELECT count(*) FROM rejected_messages WHERE topic = ?", record.topic()));
            System.out.println("T-D2 | P13 (JDBC): aynı konum ikinci kez eklenmedi (ilk=" + first + ", ikinci=" + second + ")");
        }
    }

    /** İki ayrı bağlantıda iki işlemci aynı mesajları aynı anda işler; {@code reversed} ise ikincisi ters sırada. */
    private static void concurrentBatches(boolean reversed) throws Exception {
        ProcessingConfig.DbSettings s = settings();
        String run = runId();
        List<InboundRecord> records = new ArrayList<>(MESSAGE_COUNT);
        List<UUID> ids = new ArrayList<>(MESSAGE_COUNT);
        int anomalies = 0;
        for (int i = 0; i < MESSAGE_COUNT; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            boolean anomaly = i % 10 == 0;
            anomalies += anomaly ? 1 : 0;
            records.add(TestData.record(i, TestData.reading(id, "u7-" + run + "-" + (i % 3), SensorType.TEMPERATURE,
                    anomaly ? 90 : 25)));
        }
        List<InboundRecord> other = new ArrayList<>(records);
        if (reversed) {
            Collections.reverse(other);
        }

        ProcessingStats statsA = new ProcessingStats();
        ProcessingStats statsB = new ProcessingStats();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (JdbcReadingStore a = new JdbcReadingStore(s); JdbcReadingStore b = new JdbcReadingStore(s);
             Connection watcher = open(s)) {
            a.verifySchema(ProcessingMain.REQUIRED_SCHEMA_VERSION);
            // Cihazlar önceden kayıtlı olsun: aksi halde ikinci işlemci daha ilk cihaz satırında bekler ve yarış olmaz
            for (int d = 0; d < 3; d++) {
                SensorReading device = TestData.temperature(UUID.randomUUID(), "u7-" + run + "-" + d, 20);
                a.inTransaction(tx -> tx.ensureDevice(device));
            }
            BatchProcessor processorA = new BatchProcessor(a, statsA, Clock.systemUTC());
            BatchProcessor processorB = new BatchProcessor(b, statsB, Clock.systemUTC());
            CyclicBarrier start = new CyclicBarrier(2);
            Future<Integer> retriesA = pool.submit(() -> {
                start.await();
                return processWithRetry(processorA, records);
            });
            Future<Integer> retriesB = pool.submit(() -> {
                start.await();
                return processWithRetry(processorB, other);
            });
            int retries = retriesA.get(60, TimeUnit.SECONDS) + retriesB.get(60, TimeUnit.SECONDS);

            java.sql.Array array = watcher.createArrayOf("uuid", ids.toArray());
            long rows = count(watcher, "SELECT count(*) FROM readings WHERE event_id = ANY(?)", array);
            long alarms = count(watcher, "SELECT count(*) FROM alarms a JOIN readings r ON r.id = a.reading_id "
                    + "WHERE r.event_id = ANY(?)", array);
            long multiple = count(watcher, "SELECT count(*) FROM (SELECT a.reading_id FROM alarms a JOIN readings r "
                    + "ON r.id = a.reading_id WHERE r.event_id = ANY(?) GROUP BY a.reading_id HAVING count(*) > 1) x", array);

            System.out.println("T-D2 | " + (reversed ? "ters sıra" : "aynı sıra") + ": mesaj=" + MESSAGE_COUNT
                    + " satır=" + rows + " kaydedilen=" + statsA.savedCount() + "+" + statsB.savedCount()
                    + " mükerrer=" + statsA.duplicateCount() + "+" + statsB.duplicateCount() + " alarm=" + alarms
                    + " kilitlenme_sonrası_yeniden_deneme=" + retries);
            assertEquals(MESSAGE_COUNT, rows, "her mesaj tek satır");
            assertEquals(MESSAGE_COUNT, statsA.savedCount() + statsB.savedCount(), "toplam kaydedilen");
            assertEquals(MESSAGE_COUNT, statsA.duplicateCount() + statsB.duplicateCount(), "toplam mükerrer");
            assertEquals(anomalies, alarms, "eşik dışı her mesaj için tek alarm");
            assertEquals(0, multiple, "çoklu alarm yok");
        } finally {
            pool.shutdownNow();
        }
    }

    /** ProcessingLoop gibi: geçici hatada (burada kilitlenme, 40P01) aynı grubu yeniden dener; deneme sayısını döndürür. */
    private static int processWithRetry(BatchProcessor processor, List<InboundRecord> records) throws Exception {
        int retries = 0;
        while (true) {
            try {
                processor.process(records);
                return retries;
            } catch (StoreException e) {
                if (e.kind() != StoreException.Kind.TRANSIENT || retries >= 5) {
                    throw e;
                }
                retries++;
                System.out.println("T-D2 | geçici hata, yeniden deneme: " + e.getMessage());
                Thread.sleep(200);
            }
        }
    }
}
