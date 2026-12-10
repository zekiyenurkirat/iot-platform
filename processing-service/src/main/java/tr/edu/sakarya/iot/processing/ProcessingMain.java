package tr.edu.sakarya.iot.processing;

import java.time.Clock;
import java.util.Properties;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * İşleme servisi: Kafka (sensor.readings) → PostgreSQL.
 *
 * <p>Çıkış kodu: 0 normal kapanış (Ctrl+C), 1 başlatılamadı ya da kurtarılamaz hata, 2 hatalı ayar.
 * Bu sınıfta statik logger YOKTUR: log zaman damgasının UTC olması için JVM saat dilimi, ilk logger oluşmadan önce
 * ayarlanmalıdır.
 */
public final class ProcessingMain {

    /** Beklenen en düşük Flyway sürümü (V5: duplicate_events). Yanlış/eski veritabanına bağlanmayı önler. */
    static final int REQUIRED_SCHEMA_VERSION = 6;

    private ProcessingMain() {
    }

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        if (args.length > 0 && ("--help".equals(args[0]) || "-h".equals(args[0]))) {
            System.out.println(usage());
            System.exit(0);
        }
        ProcessingConfig.ParseResult parsed = ProcessingConfig.fromEnv(System.getenv());
        if (!parsed.ok()) {
            System.err.println("Hatalı ayarlar:");
            parsed.errors().forEach(e -> System.err.println(" - " + e));
            System.err.println("Yardım için: --help");
            System.exit(2);
        }
        int code = run(parsed.config());
        Runtime.getRuntime().halt(code);
    }

    static int run(ProcessingConfig config) {
        Logger log = LoggerFactory.getLogger("ProcessingMain");
        log.info("İşleme servisi başlıyor: {}", config.describe());

        ProcessingStats stats = new ProcessingStats();
        JdbcReadingStore store = new JdbcReadingStore(config.db());
        try {
            store.verifySchema(REQUIRED_SCHEMA_VERSION);
            log.info("Şema doğrulandı (Flyway sürümü >= {})", REQUIRED_SCHEMA_VERSION);
        } catch (StoreException e) {
            log.error("Başlatılamadı: {}", e.getMessage());
            store.close();
            return 1;
        }

        KafkaConsumer<String, byte[]> consumer;
        try {
            consumer = new KafkaConsumer<>(consumerProperties(config));
        } catch (RuntimeException e) {
            log.error("Kafka tüketicisi oluşturulamadı. Windows'ta 'Invalid argument: connect' görüyorsanız servisi "
                    + "scripts\\run-processing.ps1 ile başlatın (-Djdk.net.unixdomain.tmpdir; problem notları P8). İç neden:", e);
            store.close();
            return 1;
        }

        BatchProcessor processor = new BatchProcessor(store, stats, Clock.systemUTC());
        ProcessingLoop loop = new ProcessingLoop(consumer, processor, stats, config.kafkaTopic(), config.pollTimeout(),
                config.retryInitialMs(), config.retryMaxMs());

        ScheduledExecutorService reporter = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "sayac-raporu");
            t.setDaemon(true);
            return t;
        });
        long intervalSeconds = config.statsInterval().toSeconds();
        reporter.scheduleAtFixedRate(() -> log.info("[sayaç] {}", stats.line()),
                intervalSeconds, intervalSeconds, TimeUnit.SECONDS);

        // Ctrl+C: kanca yalnızca döngüyü durdurur, kapanışı ana iş parçacığı yapar (özet tam yazılsın)
        Thread mainThread = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            loop.stop();
            try {
                mainThread.join(60_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "kapanis-kancasi"));

        int code = 0;
        log.info("İşleme servisi çalışıyor. Durdurmak için Ctrl+C.");
        try {
            loop.run();
        } catch (StoreException e) {
            log.error("Kurtarılamaz veritabanı hatası; servis duruyor, offset ilerletilmedi: {}", e.getMessage());
            code = 1;
        } catch (RuntimeException e) {
            log.error("Beklenmeyen hata; servis duruyor, offset ilerletilmedi", e);
            code = 1;
        } finally {
            reporter.shutdownNow();
            store.close();
        }

        System.out.println(summary(stats, code == 0));
        return code;
    }

    static Properties consumerProperties(ProcessingConfig config) {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, config.kafkaBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, config.groupId());
        p.put(ConsumerConfig.CLIENT_ID_CONFIG, config.groupId() + "-1");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        // Offset'i yalnızca ProcessingLoop kaydeder (veritabanı COMMIT'inden sonra). Otomatik kayıt KAPALI.
        p.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        // Yalnızca grubun kayıtlı offset'i YOKSA geçerlidir (ilk çalıştırma): earliest = konunun başından oku
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, config.offsetReset());
        p.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, String.valueOf(config.maxPollRecords()));
        return p;
    }

    static String summary(ProcessingStats s, boolean clean) {
        StringBuilder sb = new StringBuilder("=== İşleme servisi özeti ===\n");
        line(sb, "alınan (işlenmesi tamamlanan)", s.receivedCount());
        line(sb, "kaydedilen (yeni satır)", s.savedCount());
        line(sb, "mükerrer (zaten kayıtlı)", s.duplicateCount());
        line(sb, "alarm", s.alarmCount());
        line(sb, "reddedilen (tabloya yazılan)", s.rejectedCount());
        line(sb, "reddedilen, zaten kayıtlıydı", s.rejectedAlreadyRecordedCount());
        line(sb, "veritabanı hatası", s.errorCount());
        line(sb, "toplu işlem", s.batchCount());
        line(sb, "kayıt kayıt geri dönüş", s.fallbackCount());
        line(sb, "kaydedilen offset", s.offsetCommitCount());
        line(sb, "başarısız offset kaydı", s.commitFailureCount());
        long balance = s.receivedCount() - s.savedCount() - s.duplicateCount() - s.rejectedCount()
                - s.rejectedAlreadyRecordedCount();
        sb.append("denge (alınan - kaydedilen - mükerrer - reddedilen - zaten kayıtlı ret, 0 olmalı): ")
                .append(balance).append('\n');
        sb.append(clean ? "SONUÇ: TEMİZ KAPANIŞ\n" : "SONUÇ: HATAYLA DURDU (offset ilerletilmeyen mesajlar yeniden okunacak)\n");
        return sb.toString();
    }

    private static void line(StringBuilder sb, String label, long value) {
        sb.append(String.format("%-36s: %d%n", label, value));
    }

    static String usage() {
        return """
                İşleme servisi: Kafka'dan (sensor.readings) okur, PostgreSQL'e yazar, eşik aşımında alarm üretir.
                Offset yalnızca veritabanı COMMIT'inden sonra kaydedilir; mükerrer eventId tek satır oluşturur.

                Ayarlar ortam değişkenleridir (parola dahil; komut satırından alınmaz):
                  DB_HOST=localhost  DB_PORT (zorunlu)  DB_NAME=iotdb  DB_USER=iot_processing  DB_PASSWORD (zorunlu)
                  KAFKA_BOOTSTRAP_SERVERS=localhost:9092  KAFKA_TOPIC=sensor.readings
                  PROCESSING_GROUP_ID=iot-processing
                  PROCESSING_OFFSET_RESET=earliest   (yalnızca grubun kayıtlı offset'i yoksa: ilk çalıştırma)
                  PROCESSING_MAX_POLL_RECORDS=500  PROCESSING_POLL_TIMEOUT_MS=500
                  PROCESSING_RETRY_INITIAL_MS=1000  PROCESSING_RETRY_MAX_MS=30000
                  PROCESSING_STATS_INTERVAL_SECONDS=10

                Çıkış kodu: 0 normal kapanış, 1 başlatılamadı/kurtarılamaz hata, 2 hatalı ayar.
                Durdurmak için Ctrl+C. Windows'ta: scripts\\run-processing.ps1 (JAVA_HOME ve .env gerekir).
                """;
    }
}
