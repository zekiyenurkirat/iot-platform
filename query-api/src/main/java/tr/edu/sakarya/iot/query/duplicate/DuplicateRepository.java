package tr.edu.sakarya.iot.query.duplicate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tr.edu.sakarya.iot.common.model.SensorType;

@Repository
public class DuplicateRepository {

    private final JdbcClient jdbc;

    public DuplicateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** En son yakalanan önce. {@code cause} ve {@code deviceId} boşsa o filtre uygulanmaz. */
    public List<DuplicateEvent> find(DuplicateCause cause, String deviceId, int limit, long offset) {
        Map<String, Object> params = new HashMap<>();
        String where = where(cause, deviceId, params);
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql("SELECT d.event_id, d.device_id, d.cause, d.detected_at, v.sensor_type, v.unit, r.value, "
                        + "r.measured_at, d.topic, d.kafka_partition, d.kafka_offset, d.kafka_timestamp "
                        + "FROM duplicate_events d JOIN readings r ON r.event_id = d.event_id "
                        + "JOIN devices v ON v.device_id = r.device_id" + where
                        + " ORDER BY d.id DESC LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, row) -> map(rs))
                .list();
    }

    public long count(DuplicateCause cause, String deviceId) {
        Map<String, Object> params = new HashMap<>();
        String where = where(cause, deviceId, params);
        return jdbc.sql("SELECT count(*) FROM duplicate_events d" + where).params(params).query(Long.class).single();
    }

    private static String where(DuplicateCause cause, String deviceId, Map<String, Object> params) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (cause != null) {
            where.append(" AND d.cause = :cause");
            params.put("cause", cause.name());
        }
        if (deviceId != null) {
            where.append(" AND d.device_id = :id");
            params.put("id", deviceId);
        }
        return where.toString();
    }

    private static DuplicateEvent map(ResultSet rs) throws SQLException {
        return new DuplicateEvent(rs.getObject(1, UUID.class), rs.getString(2), DuplicateCause.valueOf(rs.getString(3)),
                instant(rs, 4), SensorType.valueOf(rs.getString(5)), rs.getString(6), rs.getDouble(7), instant(rs, 8),
                rs.getString(9), rs.getInt(10), rs.getLong(11), instant(rs, 12));
    }

    private static Instant instant(ResultSet rs, int column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
