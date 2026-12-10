package tr.edu.sakarya.iot.ingestion;

import java.time.Duration;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Veri alım servisi: MQTT (Mosquitto) → doğrulama → Kafka (sensor.readings).
 *
 * <p>Çıkış kodu: 0 normal kapanış (Ctrl+C servis için normal durdurmadır), 1 başlatılamadı, 2 hatalı ayar.
 * Bu sınıfta statik logger YOKTUR: log zaman damgasının UTC olması için JVM saat dilimi, ilk logger oluşmadan önce
 * ayarlanmalıdır.
 */
public final class IngestionMain {

    private IngestionMain() {
    }

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        if (args.length > 0 && ("--help".equals(args[0]) || "-h".equals(args[0]))) {
            System.out.println(usage());
            System.exit(0);
        }
        IngestionConfig.ParseResult parsed = IngestionConfig.fromEnv(System.getenv());
        if (!parsed.ok()) {
            System.err.println("Hatalı ayarlar:");
            parsed.errors().forEach(e -> System.err.println(" - " + e));
            System.err.println("Yardım için: --help");
            System.exit(2);
        }
        int code = run(parsed.config());
        Runtime.getRuntime().halt(code);
    }

    static int run(IngestionConfig config) {
        Logger log = LoggerFactory.getLogger("IngestionMain");
        log.info("Veri alım servisi başlıyor: {}", config.describe());

        IngestionStats stats = new IngestionStats();
        ExecutorService ackExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ack-gonderici");
            t.setDaemon(true);
            return t;
        });

        KafkaReadingSink sink;
        try {
            sink = new KafkaReadingSink(config);
        } catch (RuntimeException e) {
            log.error("Kafka üreticisi oluşturulamadı (iç neden aşağıda)", e);
            return 1;
        }

        // OrderedAcker, onayı MqttReceiver ile gönderir; MqttReceiver de OrderedAcker'a ihtiyaç duyar
        AtomicReference<MqttReceiver> receiverRef = new AtomicReference<>();
        OrderedAcker acker = new OrderedAcker((generation, messageId, qos) -> receiverRef.get().ack(generation, messageId, qos),
                ackExecutor, stats);
        MqttReceiver receiver = new MqttReceiver(config, acker, stats);
        receiverRef.set(receiver);
        Ingestor ingestor = new Ingestor(new InboundValidator(config.maxPayloadBytes()), sink, acker, stats, receiver);

        ScheduledExecutorService reporter = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "sayac-raporu");
            t.setDaemon(true);
            return t;
        });
        long intervalSeconds = config.statsInterval().toSeconds();
        reporter.scheduleAtFixedRate(() -> log.info("[sayaç] {}", stats.line(acker.pendingCount())),
                intervalSeconds, intervalSeconds, TimeUnit.SECONDS);

        // Ctrl+C: kanca yalnızca durma işareti verir, kapanışı ana iş parçacığı yapar (özet tam yazılsın)
        CountDownLatch stopLatch = new CountDownLatch(1);
        Thread mainThread = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            stopLatch.countDown();
            try {
                mainThread.join(60_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "kapanis-kancasi"));

        receiver.start(ingestor);
        log.info("Veri alım servisi çalışıyor. Durdurmak için Ctrl+C.");
        try {
            stopLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Düzgün kapanış. Aboneliği KALDIRMAYIZ (kalıcı oturum: servis kapalıyken gelen mesajlar broker'da beklesin).
        log.info("Kapanış başladı: bekleyen {} mesajın Kafka onayı bekleniyor (en çok {} sn)",
                acker.pendingCount(), config.drainTimeout().toSeconds());
        boolean drained = acker.awaitDrained(config.drainTimeout());
        waitForAckExecutor(ackExecutor, log);   // sıradaki onaylar gönderilsin
        receiver.stop(Duration.ofSeconds(10));  // DISCONNECT; oturum broker'da kalır
        sink.close(Duration.ofSeconds(10));
        reporter.shutdownNow();
        ackExecutor.shutdownNow();

        System.out.println(summary(stats, acker.pendingCount(), drained));
        return 0;
    }

    /** Tek iş parçacıklı onay yürütücüsünün şimdiye kadar sıraya konan işleri bitirmesini bekler. */
    private static void waitForAckExecutor(ExecutorService ackExecutor, Logger log) {
        try {
            ackExecutor.submit(() -> { }).get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Onay yürütücüsü beklenirken: {}", e.toString());
        }
    }

    static String summary(IngestionStats s, int pending, boolean drained) {
        StringBuilder sb = new StringBuilder("=== Veri alım servisi özeti ===\n");
        line(sb, "alınan", s.receivedCount());
        line(sb, "Kafka'ya yazılan", s.kafkaWrittenCount());
        line(sb, "reddedilen", s.rejectedCount());
        line(sb, "Kafka hatası", s.kafkaFailedCount());
        line(sb, "beklenmeyen işlem hatası", s.processingErrorCount());
        line(sb, "gönderilen MQTT onayı", s.acksSentCount());
        line(sb, "bekleyen (onaylanmamış)", pending);
        line(sb, "yeniden bağlanma", s.reconnectCount());
        line(sb, "eski bağlantıya ait yok sayılan", s.staleIgnoredCount());
        line(sb, "yeniden bağlanmada atılan bekleyen", s.discardedOnResetCount());
        sb.append(drained
                ? "SONUÇ: TEMİZ KAPANIŞ (bekleyen mesaj yok)\n"
                : "SONUÇ: KAPANIŞ SÜRESİ DOLDU; onaylanmamış mesajlar sonraki bağlanışta broker tarafından yeniden iletilecek\n");
        return sb.toString();
    }

    private static void line(StringBuilder sb, String label, long value) {
        sb.append(String.format("%-36s: %d%n", label, value));
    }

    static String usage() {
        return """
                Veri alım servisi: MQTT'den (Mosquitto) okur, doğrular, Kafka'ya (sensor.readings) yazar.
                MQTT onayı (PUBACK) yalnızca Kafka yazımı onaylandıktan sonra verilir.

                Ayarlar ortam değişkenleridir (parola dahil; komut satırından alınmaz):
                  MQTT_HOST=localhost  MQTT_PORT (zorunlu)  MQTT_CA_FILE (zorunlu)  MQTT_USERNAME  MQTT_PASSWORD
                  MQTT_CLIENT_ID=iot-ingestion-1   (kalıcı oturum için SABİT kalmalı; tek servis örneği)
                  MQTT_TOPIC_FILTER=sensors/#
                  KAFKA_BOOTSTRAP_SERVERS=localhost:9092  KAFKA_TOPIC=sensor.readings
                  KAFKA_DELIVERY_TIMEOUT_MS=120000        (bu sürede yazılamazsa bağlantı yenilenir)
                  INGESTION_MAX_PAYLOAD_BYTES=4096
                  INGESTION_STATS_INTERVAL_SECONDS=10  INGESTION_DRAIN_TIMEOUT_SECONDS=10

                Çıkış kodu: 0 normal kapanış, 1 başlatılamadı, 2 hatalı ayar.
                Durdurmak için Ctrl+C. Windows'ta gerçek java.exe için: scripts\\run-ingestion.ps1 (JAVA_HOME gerekir).
                """;
    }
}
