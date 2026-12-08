package tr.edu.sakarya.iot.ingestion;

import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;

/**
 * Doğrulanmış okumayı Kafka'ya yazar: anahtar deviceId, değer JSON metni.
 *
 * <p>Güvenceler: {@code acks=all} ve {@code enable.idempotence=true} (Kafka belgesine göre idempotence için
 * acks=all, retries>0 ve max.in.flight<=5 gerekir). Idempotent producer yalnızca AYNI producer oturumundaki yeniden
 * denemeleri tekilleştirir; servis yeniden başlayınca ya da MQTT mesajı yeniden iletince oluşan mükerrerleri
 * tekilleştirmez, onları işleme servisinde UNIQUE(event_id) tekilleştirir.
 */
public final class KafkaReadingSink implements ReadingSink, AutoCloseable {

    private final Producer<String, String> producer;
    private final String topic;

    public KafkaReadingSink(IngestionConfig config) {
        this(new KafkaProducer<>(producerProperties(config.kafkaBootstrapServers(), config.kafkaDeliveryTimeoutMs())),
                config.kafkaTopic());
    }

    /** Testlerde sahte üretici verilebilir. */
    KafkaReadingSink(Producer<String, String> producer, String topic) {
        this.producer = producer;
        this.topic = topic;
    }

    static Properties producerProperties(String bootstrapServers, long deliveryTimeoutMs) {
        Properties p = new Properties();
        p.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        p.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        p.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        p.put(ProducerConfig.CLIENT_ID_CONFIG, "iot-ingestion");
        p.put(ProducerConfig.ACKS_CONFIG, "all");
        p.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");
        p.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, "5");
        // Teslim süresi dolunca Kafka yazımı başarısız sayılır; o zaman servis bağlantıyı yeniler (ADR-0006).
        // delivery.timeout.ms >= request.timeout.ms + linger.ms olmalı
        p.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, Long.toString(deliveryTimeoutMs));
        p.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, Long.toString(Math.min(30_000L, deliveryTimeoutMs - 1_000L)));
        p.put(ProducerConfig.LINGER_MS_CONFIG, "5");
        // Kafka'ya hiç ulaşılamıyorsa send() sonsuza kadar beklemesin (MQTT geri çağrısı takılı kalmasın)
        p.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, "10000");
        return p;
    }

    @Override
    public CompletableFuture<Void> send(String key, String value) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        producer.send(new ProducerRecord<>(topic, key, value), (metadata, error) -> {
            if (error == null) {
                result.complete(null);
            } else {
                result.completeExceptionally(error);
            }
        });
        return result;
    }

    /** Bekleyen yazımları bitirir ve üreticiyi kapatır. */
    public void close(Duration timeout) {
        producer.flush();
        producer.close(timeout);
    }

    @Override
    public void close() {
        close(Duration.ofSeconds(10));
    }
}
