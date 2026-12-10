package tr.edu.sakarya.iot.query.alarm;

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
import tr.edu.sakarya.iot.query.web.Limits;

@Repository
public class AlarmRepository {

    private static final String FROM = " FROM alarms a JOIN readings r ON r.id = a.reading_id "
            + "JOIN devices d ON d.device_id = r.device_id";

    private final JdbcClient jdbc;

    public AlarmRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** En yeni alarm önce; zaman aralığı alarmın oluşma zamanına göredir (idx_alarms_created_at). */
    public List<Alarm> find(String deviceId, Instant from, Instant to, int limit, long offset) {
        Map<String, Object> params = new HashMap<>();
        String where = where(deviceId, from, to, params);
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql("SELECT a.id, a.message, a.created_at, r.event_id, r.device_id, d.sensor_type, d.unit, r.value, "
                        + "r.measured_at" + FROM + where + " ORDER BY a.created_at DESC, a.id DESC LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, row) -> map(rs))
                .list();
    }

    public long count(String deviceId, Instant from, Instant to) {
        Map<String, Object> params = new HashMap<>();
        String where = where(deviceId, from, to, params);
        return jdbc.sql("SELECT count(*)" + FROM + where).params(params).query(Long.class).single();
    }

    private static String where(String deviceId, Instant from, Instant to, Map<String, Object> params) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (deviceId != null) {
            where.append(" AND r.device_id = :id");
            params.put("id", deviceId);
        }
        if (from != null) {
            where.append(" AND a.created_at >= :from");
            params.put("from", Limits.utc(from));
        }
        if (to != null) {
            where.append(" AND a.created_at < :to");
            params.put("to", Limits.utc(to));
        }
        return where.toString();
    }

    private static Alarm map(ResultSet rs) throws SQLException {
        return new Alarm(rs.getLong(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class).toInstant(),
                rs.getObject(4, UUID.class), rs.getString(5), SensorType.valueOf(rs.getString(6)), rs.getString(7),
                rs.getDouble(8), rs.getObject(9, OffsetDateTime.class).toInstant());
    }
}
