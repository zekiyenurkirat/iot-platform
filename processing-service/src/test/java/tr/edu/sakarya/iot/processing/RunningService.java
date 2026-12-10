package tr.edu.sakarya.iot.processing;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.testsupport.TestKafka;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * Entegrasyon testlerinde işleme servisinin gerçek döngüsü: servisle aynı ayar okuma, aynı tüketici özellikleri,
 * aynı veritabanı rolü. Yalnızca Kafka ve PostgreSQL test kapsayıcılarıdır.
 */
final class RunningService implements AutoCloseable {

    final ProcessingStats stats = new ProcessingStats();
    private final ProcessingLoop loop;
    private final JdbcReadingStore store;
    private final Thread thread;
    private volatile Throwable failure;

    RunningService(String topic, String group) {
        TestPostgres db = TestPostgres.get();
        ProcessingConfig.ParseResult parsed = ProcessingConfig.fromEnv(Map.of(
                "DB_HOST", "127.0.0.1", "DB_PORT", String.valueOf(db.port()), "DB_NAME", TestPostgres.DATABASE,
                "DB_PASSWORD", db.processingPassword(), "KAFKA_BOOTSTRAP_SERVERS", TestKafka.get().bootstrapServers(),
                "KAFKA_TOPIC", topic, "PROCESSING_GROUP_ID", group, "PROCESSING_RETRY_INITIAL_MS", "100"));
        if (!parsed.ok()) {
            throw new IllegalStateException(parsed.errors().toString());
        }
        ProcessingConfig config = parsed.config();
        store = new JdbcReadingStore(config.db());
        loop = new ProcessingLoop(new KafkaConsumer<>(ProcessingMain.consumerProperties(config)),
                new BatchProcessor(store, stats, Clock.systemUTC()), stats, topic, config.pollTimeout(),
                config.retryInitialMs(), config.retryMaxMs());
        thread = new Thread(() -> {
            try {
                loop.run();
            } catch (Throwable t) {
                failure = t;
            }
        }, "test-isleme-" + group);
        thread.start();
    }

    /** Koşul sağlanana kadar bekler; döngü hata ile durduysa ya da süre dolduysa test kalır. */
    void await(BooleanSupplier condition, String what) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!condition.getAsBoolean()) {
            if (failure != null) {
                throw new AssertionError("işleme döngüsü durdu: " + what, failure);
            }
            if (System.nanoTime() > deadline) {
                throw new AssertionError("süre doldu: " + what + " (" + stats.line() + ")");
            }
            pause(50);
        }
    }

    @Override
    public void close() {
        loop.stop();
        try {
            thread.join(30_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        store.close();
        if (failure != null) {
            throw new AssertionError("işleme döngüsü hatayla durdu", failure);
        }
    }

    static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- Kafka ve veritabanı yardımcıları

    /** Okumaları verilen sırayla konuya yazar (veri alım servisinin yaptığı gibi anahtar cihaz kimliğidir). */
    static void send(String topic, List<SensorReading> readings) {
        ReadingJson json = new ReadingJson();
        try (KafkaProducer<String, byte[]> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, TestKafka.get().bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class))) {
            for (SensorReading r : readings) {
                producer.send(new ProducerRecord<>(topic, r.deviceId(), json.toJson(r).getBytes(StandardCharsets.UTF_8)))
                        .get(30, TimeUnit.SECONDS);
            }
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Kafka'ya yazılamadı", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Grubun tüketicilerine atanmış toplam bölüm sayısı (grup henüz oluşmadıysa 0). */
    static int assignedPartitions(String group) {
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                TestKafka.get().bootstrapServers()))) {
            return admin.describeConsumerGroups(List.of(group)).all().get(30, TimeUnit.SECONDS).get(group).members()
                    .stream().mapToInt(m -> m.assignment().topicPartitions().size()).sum();
        } catch (ExecutionException e) {
            return 0;   // grup henüz yok
        } catch (TimeoutException e) {
            throw new IllegalStateException("grup okunamadı", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Grubun kayıtlı (commit edilmiş) offset'i; hiç kayıt yoksa 0. */
    static long committed(String group, String topic, int partition) {
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                TestKafka.get().bootstrapServers()))) {
            var offsets = admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get(30, TimeUnit.SECONDS);
            var offset = offsets.get(new TopicPartition(topic, partition));
            return offset == null ? 0 : offset.offset();
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("offset okunamadı", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Süper kullanıcıyla tek sayı okur (yalnızca doğrulama için). */
    static long count(String sql, Object... params) {
        try (Connection c = TestPostgres.get().admin(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
