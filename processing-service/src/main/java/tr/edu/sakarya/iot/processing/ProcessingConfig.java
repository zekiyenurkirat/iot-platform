package tr.edu.sakarya.iot.processing;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Servis ayarları. Hepsi ortam değişkeninden gelir (Docker'da aynı jar aynı değişkenlerle çalışır); parola dahil.
 * Parola hiçbir hata mesajına ve log satırına yazılmaz.
 *
 * <p>DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD (zorunlu), KAFKA_BOOTSTRAP_SERVERS, KAFKA_TOPIC,
 * PROCESSING_GROUP_ID, PROCESSING_OFFSET_RESET, PROCESSING_MAX_POLL_RECORDS, PROCESSING_POLL_TIMEOUT_MS,
 * PROCESSING_RETRY_INITIAL_MS, PROCESSING_RETRY_MAX_MS, PROCESSING_STATS_INTERVAL_SECONDS.
 */
public record ProcessingConfig(
        DbSettings db,
        String kafkaBootstrapServers,
        String kafkaTopic,
        String groupId,
        String offsetReset,
        int maxPollRecords,
        Duration pollTimeout,
        long retryInitialMs,
        long retryMaxMs,
        Duration statsInterval) {

    public static final String DEFAULT_KAFKA_TOPIC = "sensor.readings";
    public static final String DEFAULT_GROUP_ID = "iot-processing";

    /** Veritabanı bağlantı bilgisi. {@link #toString()} parolayı gizler. */
    public record DbSettings(String host, int port, String name, String user, String password) {

        public String jdbcUrl() {
            return "jdbc:postgresql://" + host + ":" + port + "/" + name;
        }

        /** Parolasız, loga yazılabilir hedef. */
        public String target() {
            return host + ":" + port + "/" + name + " (kullanıcı=" + user + ")";
        }

        @Override
        public String toString() {
            return "DbSettings[host=" + host + ", port=" + port + ", name=" + name + ", user=" + user
                    + ", password=****]";
        }
    }

    public record ParseResult(ProcessingConfig config, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static ParseResult fromEnv(Map<String, String> env) {
        List<String> errors = new ArrayList<>();

        String host = text(env, "DB_HOST", "localhost");
        if (!host.matches("[A-Za-z0-9._-]{1,253}")) {
            errors.add("DB_HOST yalnızca harf, rakam, '.', '_' ve '-' içermeli");
        }
        // Varsayılan port yoktur: yanlış veritabanına bağlanmamak için port açıkça verilir (problem notları P10)
        if (text(env, "DB_PORT", null) == null) {
            errors.add("DB_PORT zorunlu (scripts/run-processing.ps1 .env'deki POSTGRES_HOST_PORT'u verir)");
        }
        int port = integer(env, "DB_PORT", 1, 1, 65535, errors);
        String name = text(env, "DB_NAME", "iotdb");
        if (!name.matches("[A-Za-z0-9_.-]{1,63}")) {
            errors.add("DB_NAME yalnızca harf, rakam, '.', '_' ve '-' içermeli");
        }
        String user = text(env, "DB_USER", "iot_processing");   // en az yetkili rol (V6)
        String password = text(env, "DB_PASSWORD", null);
        if (password == null) {
            errors.add("DB_PASSWORD zorunlu (ortam değişkeni olarak verilmeli)");
        }

        String bootstrap = text(env, "KAFKA_BOOTSTRAP_SERVERS", "localhost:9092");
        String topic = text(env, "KAFKA_TOPIC", DEFAULT_KAFKA_TOPIC);
        if (!topic.matches("[A-Za-z0-9._-]{1,249}")) {
            errors.add("KAFKA_TOPIC yalnızca harf, rakam, '.', '_' ve '-' içermeli (1-249 karakter)");
        }
        String groupId = text(env, "PROCESSING_GROUP_ID", DEFAULT_GROUP_ID);
        String offsetReset = text(env, "PROCESSING_OFFSET_RESET", "earliest");
        if (!offsetReset.equals("earliest") && !offsetReset.equals("latest")) {
            errors.add("PROCESSING_OFFSET_RESET 'earliest' ya da 'latest' olmalı");
        }
        int maxPoll = integer(env, "PROCESSING_MAX_POLL_RECORDS", 500, 1, 5000, errors);
        int pollMs = integer(env, "PROCESSING_POLL_TIMEOUT_MS", 500, 10, 10_000, errors);
        int retryInitial = integer(env, "PROCESSING_RETRY_INITIAL_MS", 1_000, 10, 60_000, errors);
        int retryMax = integer(env, "PROCESSING_RETRY_MAX_MS", 30_000, 10, 120_000, errors);
        if (retryMax < retryInitial) {
            errors.add("PROCESSING_RETRY_MAX_MS, PROCESSING_RETRY_INITIAL_MS'den küçük olamaz");
        }
        int statsSeconds = integer(env, "PROCESSING_STATS_INTERVAL_SECONDS", 10, 1, 3600, errors);

        if (!errors.isEmpty()) {
            return new ParseResult(null, List.copyOf(errors));
        }
        return new ParseResult(new ProcessingConfig(new DbSettings(host, port, name, user, password), bootstrap, topic,
                groupId, offsetReset, maxPoll, Duration.ofMillis(pollMs), retryInitial, retryMax,
                Duration.ofSeconds(statsSeconds)), List.of());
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
        return "veritabanı=" + db.target() + ", kafka=" + kafkaBootstrapServers + ", konu=" + kafkaTopic
                + ", grup=" + groupId + ", başlangıç=" + offsetReset + " (yalnızca grubun kayıtlı offset'i yoksa),"
                + " toplu işlem en çok " + maxPollRecords + " kayıt";
    }
}
