package tr.edu.sakarya.iot.processing;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Properties;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.common.util.LogSanitizer;

/**
 * PostgreSQL gerçekleştirimi (düz JDBC). Tek bağlantı kullanılır: tek tüketici iş parçacığı olduğundan bağlantı havuzu
 * (HikariCP vb.) gereksizdir. Bağlantı kopunca bir sonraki işlemde yeniden kurulur.
 *
 * <p>Zamanlar: PgJDBC {@code Instant} desteklemez, {@code timestamptz} için {@code OffsetDateTime} kullanılır;
 * hepsi UTC (+00:00) yazılır.
 */
public final class JdbcReadingStore implements ReadingStore {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcReadingStore.class);

    static final String SELECT_THRESHOLDS = "SELECT sensor_type, min_value, max_value FROM thresholds";
    static final String INSERT_DEVICE =
            "INSERT INTO devices (device_id, sensor_type, unit) VALUES (?, ?, ?) ON CONFLICT (device_id) DO NOTHING";
    static final String SELECT_DEVICE_TYPE = "SELECT sensor_type FROM devices WHERE device_id = ?";
    static final String INSERT_READING =
            "INSERT INTO readings (event_id, device_id, value, measured_at, received_at, "
                    + "kafka_topic, kafka_partition, kafka_offset, kafka_timestamp) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT (event_id) DO NOTHING RETURNING id";
    /** Neden, satırın geldiği Kafka konumuyla karşılaştırılarak veritabanında belirlenir (V5). */
    static final String INSERT_DUPLICATE =
            "INSERT INTO duplicate_events (event_id, device_id, cause, topic, kafka_partition, kafka_offset, "
                    + "kafka_timestamp, detected_at) "
                    + "SELECT r.event_id, ?, CASE WHEN r.kafka_offset IS NULL THEN 'BILINMIYOR' "
                    + "WHEN r.kafka_topic = ? AND r.kafka_partition = ? AND r.kafka_offset = ? AND r.kafka_timestamp = ? "
                    + "THEN 'YENIDEN_OKUMA' ELSE 'TEKRAR_GONDERIM' END, ?, ?, ?, ?, ? "
                    + "FROM readings r WHERE r.event_id = ? "
                    + "ON CONFLICT (topic, kafka_partition, kafka_offset, kafka_timestamp) DO NOTHING";
    static final String INSERT_ALARM =
            "INSERT INTO alarms (reading_id, message, created_at) VALUES (?, ?, ?) ON CONFLICT (reading_id) DO NOTHING";
    static final String INSERT_REJECTED =
            "INSERT INTO rejected_messages (topic, kafka_partition, kafka_offset, reason, payload, kafka_timestamp) "
                    + "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (topic, kafka_partition, kafka_offset, kafka_timestamp) DO NOTHING";
    static final String SELECT_SCHEMA_VERSION =
            "SELECT coalesce(max(CAST(version AS integer)), 0) FROM flyway_schema_history "
                    + "WHERE success AND version IS NOT NULL";

    private static final int MAX_PAYLOAD_CHARS = 2000;

    private final ProcessingConfig.DbSettings settings;
    private Connection connection;
    private PreparedStatement insertDevice;
    private PreparedStatement selectDeviceType;
    private PreparedStatement insertReading;
    private PreparedStatement insertAlarm;
    private PreparedStatement insertRejected;
    private PreparedStatement insertDuplicate;

    public JdbcReadingStore(ProcessingConfig.DbSettings settings) {
        this.settings = settings;
    }

    @Override
    public void verifySchema(int requiredVersion) throws StoreException {
        try {
            ensureOpen();
            int version;
            try (PreparedStatement ps = connection.prepareStatement(SELECT_SCHEMA_VERSION);
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                version = rs.getInt(1);
            }
            connection.rollback();   // salt okuma işlemini kapat
            if (version < requiredVersion) {
                throw new StoreException(StoreException.Kind.FATAL, "Veritabanı şeması güncel değil (sürüm " + version
                        + ", gereken en az " + requiredVersion + "). Önce: docker compose up -d (flyway işi göçleri uygular)");
            }
        } catch (SQLException e) {
            closeQuietly();
            String hint = "42P01".equals(e.getSQLState())
                    ? " (flyway_schema_history yok: bu veritabanı bu projenin veritabanı olmayabilir; port/ad doğru mu?)"
                    : "";
            throw classify(e, "Şema sürümü okunamadı" + hint);
        }
    }

    @Override
    public <T> T inTransaction(TxWork<T> work) throws StoreException {
        try {
            ensureOpen();
        } catch (SQLException e) {
            throw classify(e, "Veritabanına bağlanılamadı (" + settings.target() + ")");
        }
        try {
            T result = work.run(new JdbcTx());
            connection.commit();
            return result;
        } catch (StoreException e) {
            rollbackQuietly();
            if (e.kind() == StoreException.Kind.TRANSIENT) {
                closeQuietly();   // bağlantının durumu belirsiz: sıfırdan kur
            }
            throw e;
        } catch (SQLException e) {   // commit() hatası
            rollbackQuietly();
            closeQuietly();
            throw classify(e, "COMMIT başarısız");
        } catch (RuntimeException e) {
            rollbackQuietly();
            throw e;
        }
    }

    @Override
    public void close() {
        closeQuietly();
    }

    private void ensureOpen() throws SQLException {
        if (connection != null) {
            return;
        }
        Properties props = new Properties();
        props.setProperty("user", settings.user());
        props.setProperty("password", settings.password());
        props.setProperty("ApplicationName", "iot-processing");
        props.setProperty("connectTimeout", "5");      // saniye
        props.setProperty("socketTimeout", "30");      // saniye: takılan bir sorgu servisi sonsuza dek bekletmesin
        props.setProperty("tcpKeepAlive", "true");
        Connection c = DriverManager.getConnection(settings.jdbcUrl(), props);
        try {
            c.setAutoCommit(false);
            insertDevice = c.prepareStatement(INSERT_DEVICE);
            selectDeviceType = c.prepareStatement(SELECT_DEVICE_TYPE);
            insertReading = c.prepareStatement(INSERT_READING);
            insertAlarm = c.prepareStatement(INSERT_ALARM);
            insertRejected = c.prepareStatement(INSERT_REJECTED);
            insertDuplicate = c.prepareStatement(INSERT_DUPLICATE);
        } catch (SQLException e) {
            try {
                c.close();
            } catch (SQLException ignored) {
                // asıl hata önemli
            }
            throw e;
        }
        connection = c;
        LOG.info("Veritabanına bağlanıldı: {}", settings.target());
    }

    private void rollbackQuietly() {
        if (connection == null) {
            return;
        }
        try {
            connection.rollback();
        } catch (SQLException e) {
            LOG.warn("ROLLBACK başarısız, bağlantı kapatılıyor: {}", e.getMessage());
            closeQuietly();
        }
    }

    private void closeQuietly() {
        Connection c = connection;
        connection = null;
        insertDevice = selectDeviceType = insertReading = insertAlarm = insertRejected = insertDuplicate = null;
        if (c != null) {
            try {
                c.close();
            } catch (SQLException ignored) {
                // zaten kopmuş olabilir
            }
        }
    }

    /** Zaman dönüşümü: PgJDBC Instant'ı desteklemez; UTC OffsetDateTime'a çeviriyoruz. */
    static OffsetDateTime toUtc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /**
     * SQLState'e göre hatanın türünü belirler (bkz. {@link StoreException}). Sınıflar: 08 bağlantı, 57P sunucu
     * kapanıyor/başlıyor, 40 kilitlenme/serileştirme, 53 kaynak yetersiz, 55P03 kilit alınamadı → geçici;
     * 22 veri hatası, 23 kısıt ihlali → kayda özgü; 28 kimlik doğrulama, 3D böyle veritabanı yok, 42 tablo/sütun/yetki
     * → yapılandırma. Bilinmeyen ya da boş kod geçici sayılır.
     */
    static StoreException classify(SQLException e, String context) {
        String state = e.getSQLState();
        StoreException.Kind kind = StoreException.Kind.TRANSIENT;
        if (state != null) {
            if (state.startsWith("22") || state.startsWith("23")) {
                kind = StoreException.Kind.DATA;
            } else if (state.startsWith("28") || state.startsWith("3D") || state.startsWith("42")) {
                kind = StoreException.Kind.FATAL;
            }
        }
        String detail = LogSanitizer.clean(e.getMessage(), 300);
        return new StoreException(kind, context + " [SQLState=" + state + "]: " + detail, e);
    }

    private final class JdbcTx implements Tx {

        @Override
        public Map<SensorType, Threshold> thresholds() throws StoreException {
            Map<SensorType, Threshold> result = new EnumMap<>(SensorType.class);
            try (PreparedStatement ps = connection.prepareStatement(SELECT_THRESHOLDS);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.put(SensorType.valueOf(rs.getString(1)), new Threshold(rs.getDouble(2), rs.getDouble(3)));
                }
            } catch (SQLException e) {
                throw classify(e, "Eşikler okunamadı");
            }
            return result;
        }

        @Override
        public DeviceCheck ensureDevice(SensorReading reading) throws StoreException {
            try {
                insertDevice.setString(1, reading.deviceId());
                insertDevice.setString(2, reading.sensorType().name());
                insertDevice.setString(3, reading.unit());
                if (insertDevice.executeUpdate() == 1) {
                    return new DeviceCheck(true, reading.sensorType().name());
                }
                selectDeviceType.setString(1, reading.deviceId());
                try (ResultSet rs = selectDeviceType.executeQuery()) {
                    if (rs.next()) {
                        String registered = rs.getString(1);
                        return new DeviceCheck(registered.equals(reading.sensorType().name()), registered);
                    }
                }
            } catch (SQLException e) {
                throw classify(e, "Cihaz kaydı");
            }
            // ON CONFLICT satır eklemedi ama satır da görünmüyor: eşzamanlı silinmiş olabilir; tekrar denenir
            throw new StoreException(StoreException.Kind.TRANSIENT, "Cihaz kaydı çelişkili görünüyor: " + reading.deviceId());
        }

        @Override
        public OptionalLong insertReading(SensorReading reading, InboundRecord source, Instant receivedAt)
                throws StoreException {
            try {
                insertReading.setObject(1, reading.eventId());
                insertReading.setString(2, reading.deviceId());
                insertReading.setDouble(3, reading.value());
                insertReading.setObject(4, toUtc(reading.timestamp()));
                insertReading.setObject(5, toUtc(receivedAt));
                insertReading.setString(6, source.topic());
                insertReading.setInt(7, source.partition());
                insertReading.setLong(8, source.offset());
                insertReading.setObject(9, toUtc(source.timestamp()));
                try (ResultSet rs = insertReading.executeQuery()) {
                    return rs.next() ? OptionalLong.of(rs.getLong(1)) : OptionalLong.empty();
                }
            } catch (SQLException e) {
                throw classify(e, "Okuma yazılamadı");
            }
        }

        @Override
        public boolean insertDuplicate(SensorReading reading, InboundRecord source, Instant detectedAt)
                throws StoreException {
            try {
                insertDuplicate.setString(1, reading.deviceId());
                for (int first : new int[] {2, 6}) {   // karşılaştırmada ve yazılan sütunlarda aynı Kafka konumu
                    insertDuplicate.setString(first, source.topic());
                    insertDuplicate.setInt(first + 1, source.partition());
                    insertDuplicate.setLong(first + 2, source.offset());
                    insertDuplicate.setObject(first + 3, toUtc(source.timestamp()));
                }
                insertDuplicate.setObject(10, toUtc(detectedAt));
                insertDuplicate.setObject(11, reading.eventId());
                return insertDuplicate.executeUpdate() == 1;
            } catch (SQLException e) {
                throw classify(e, "Mükerrer kaydı yazılamadı");
            }
        }

        @Override
        public boolean insertAlarm(long readingId, String message, Instant createdAt) throws StoreException {
            try {
                insertAlarm.setLong(1, readingId);
                insertAlarm.setString(2, message);
                insertAlarm.setObject(3, toUtc(createdAt));
                return insertAlarm.executeUpdate() == 1;
            } catch (SQLException e) {
                throw classify(e, "Alarm yazılamadı");
            }
        }

        @Override
        public boolean insertRejected(InboundRecord record, String reason) throws StoreException {
            try {
                insertRejected.setString(1, record.topic());
                insertRejected.setInt(2, record.partition());
                insertRejected.setLong(3, record.offset());
                insertRejected.setString(4, LogSanitizer.clean(reason, 450));
                String body = record.value() == null ? "" : new String(record.value(), StandardCharsets.UTF_8);
                // NUL ve diğer kontrol karakterleri temizlenir: PostgreSQL text sütunu NUL (\u0000) kabul etmez
                insertRejected.setString(5, LogSanitizer.clean(body, MAX_PAYLOAD_CHARS));
                insertRejected.setObject(6, toUtc(record.timestamp()));
                return insertRejected.executeUpdate() == 1;
            } catch (SQLException e) {
                throw classify(e, "Reddedilen mesaj yazılamadı");
            }
        }
    }
}
