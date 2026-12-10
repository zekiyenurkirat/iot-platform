package tr.edu.sakarya.iot.ingestion;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;
import tr.edu.sakarya.iot.common.mqtt.MqttTls;

/**
 * Servis ayarları. Hepsi ortam değişkeninden gelir (Docker'da aynı jar aynı değişkenlerle çalışır); parola dahil.
 * Parola hiçbir hata mesajına yazılmaz.
 *
 * <p>MQTT_HOST, MQTT_PORT, MQTT_USERNAME, MQTT_PASSWORD, MQTT_CLIENT_ID, MQTT_TOPIC_FILTER, KAFKA_BOOTSTRAP_SERVERS,
 * KAFKA_TOPIC, KAFKA_DELIVERY_TIMEOUT_MS, INGESTION_MAX_PAYLOAD_BYTES, INGESTION_STATS_INTERVAL_SECONDS,
 * INGESTION_DRAIN_TIMEOUT_SECONDS.
 */
public record IngestionConfig(
        MqttConnectionSettings mqtt,
        String clientId,
        String topicFilter,
        String kafkaBootstrapServers,
        String kafkaTopic,
        long kafkaDeliveryTimeoutMs,
        int maxPayloadBytes,
        Duration statsInterval,
        Duration drainTimeout) {

    /** Sabit istemci kimliği: kalıcı oturum için yeniden bağlanırken aynı kimlik kullanılmalı (tek servis örneği). */
    public static final String DEFAULT_CLIENT_ID = "iot-ingestion-1";
    public static final String DEFAULT_TOPIC_FILTER = "sensors/#";
    public static final String DEFAULT_KAFKA_TOPIC = "sensor.readings";
    public static final int DEFAULT_MAX_PAYLOAD_BYTES = 4096;
    public static final long DEFAULT_DELIVERY_TIMEOUT_MS = 120_000;

    public record ParseResult(IngestionConfig config, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static ParseResult fromEnv(Map<String, String> env) {
        List<String> errors = new ArrayList<>();

        String host = text(env, "MQTT_HOST", "localhost");
        // Varsayılan port yoktur: yanlış brokera bağlanmamak için port açıkça verilir (problem notları P10)
        if (text(env, "MQTT_PORT", null) == null) {
            errors.add("MQTT_PORT zorunlu (scripts/run-ingestion.ps1 .env'deki MQTT_HOST_PORT'u verir)");
        }
        int port = integer(env, "MQTT_PORT", 1, 1, 65535, errors);
        String username = text(env, MqttConnectionSettings.USERNAME_ENV, null);
        String password = text(env, MqttConnectionSettings.PASSWORD_ENV, null);
        // Broker anonim bağlantıyı reddeder; eksik kimlik ya da CA ile hiç başlanmaz
        if (username == null || password == null) {
            errors.add("MQTT_USERNAME ve MQTT_PASSWORD zorunlu");
        }
        java.nio.file.Path caFile = null;
        String ca = text(env, MqttConnectionSettings.CA_FILE_ENV, null);
        if (ca == null) {
            errors.add("MQTT_CA_FILE zorunlu (brokerı doğrulayacak CA sertifikası)");
        } else {
            try {
                caFile = java.nio.file.Path.of(ca);
                MqttTls.socketFactory(caFile);
            } catch (IllegalArgumentException e) {
                errors.add(e.getMessage());
            }
        }
        MqttConnectionSettings mqtt = username == null || password == null ? null
                : new MqttConnectionSettings(host, port, username, password, caFile);

        String clientId = text(env, "MQTT_CLIENT_ID", DEFAULT_CLIENT_ID);
        String topicFilter = text(env, "MQTT_TOPIC_FILTER", DEFAULT_TOPIC_FILTER);
        String bootstrap = text(env, "KAFKA_BOOTSTRAP_SERVERS", "localhost:9092");
        String kafkaTopic = text(env, "KAFKA_TOPIC", DEFAULT_KAFKA_TOPIC);
        if (!kafkaTopic.matches("[A-Za-z0-9._-]{1,249}")) {
            errors.add("KAFKA_TOPIC yalnızca harf, rakam, '.', '_' ve '-' içermeli (1-249 karakter)");
        }
        long deliveryTimeout = integer(env, "KAFKA_DELIVERY_TIMEOUT_MS", (int) DEFAULT_DELIVERY_TIMEOUT_MS, 5_000,
                600_000, errors);
        int maxPayload = integer(env, "INGESTION_MAX_PAYLOAD_BYTES", DEFAULT_MAX_PAYLOAD_BYTES, 64, 1_048_576, errors);
        int statsSeconds = integer(env, "INGESTION_STATS_INTERVAL_SECONDS", 10, 1, 3600, errors);
        int drainSeconds = integer(env, "INGESTION_DRAIN_TIMEOUT_SECONDS", 10, 1, 300, errors);

        if (!errors.isEmpty()) {
            return new ParseResult(null, List.copyOf(errors));
        }
        return new ParseResult(new IngestionConfig(mqtt, clientId, topicFilter, bootstrap, kafkaTopic, deliveryTimeout,
                maxPayload, Duration.ofSeconds(statsSeconds), Duration.ofSeconds(drainSeconds)), List.of());
    }

    /** Boş ya da tanımsız değişken "verilmedi" sayılır. */
    private static String text(Map<String, String> env, String name, String defaultValue) {
        String value = env.get(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static int integer(Map<String, String> env, String name, int defaultValue, int min, int max,
                               List<String> errors) {
        String raw = text(env, name, null);
        if (raw == null) {
            return defaultValue;
        }
        try {
            int value = Integer.parseInt(raw);
            if (value < min || value > max) {
                errors.add(name + " " + min + " ile " + max + " arasında olmalı");
                return defaultValue;
            }
            return value;
        } catch (NumberFormatException e) {
            errors.add(name + " bir tam sayı olmalı");
            return defaultValue;
        }
    }

    /** Parolasız, loga yazılabilir özet. */
    public String describe() {
        return "mqtt=" + mqtt.serverUri() + " (kullanıcı=" + (mqtt.hasCredentials() ? mqtt.username() : "yok")
                + "), clientId=" + clientId + ", abonelik=" + topicFilter + ", kafka=" + kafkaBootstrapServers
                + ", konu=" + kafkaTopic + ", en çok " + maxPayloadBytes + " bayt, kafka teslim süresi="
                + kafkaDeliveryTimeoutMs + " ms";
    }
}
