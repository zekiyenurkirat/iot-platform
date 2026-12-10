package tr.edu.sakarya.iot.query.reading;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.query.web.Limits;

/** Okuma sorguları. Koşullar yalnızca sabit SQL parçalarından kurulur; değerler her zaman parametredir. */
@Repository
public class ReadingRepository {

    private static final String SELECT = "SELECT r.event_id, r.device_id, d.sensor_type, d.unit, r.value, "
            + "r.measured_at, r.received_at FROM readings r JOIN devices d ON d.device_id = r.device_id";

    private final JdbcClient jdbc;

    public ReadingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Bir cihazın okumaları, ölçüm zamanına göre yeniden eskiye (idx_readings_device_measured). */
    public List<Reading> findByDevice(String deviceId, Instant from, Instant to, int limit, long offset) {
        Map<String, Object> params = new HashMap<>();
        String where = deviceRange(deviceId, from, to, params);
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql(SELECT + where + " ORDER BY r.measured_at DESC, r.id DESC LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, row) -> map(rs))
                .list();
    }

    public long countByDevice(String deviceId, Instant from, Instant to) {
        Map<String, Object> params = new HashMap<>();
        String where = deviceRange(deviceId, from, to, params);
        return jdbc.sql("SELECT count(*) FROM readings r" + where).params(params).query(Long.class).single();
    }

    /** Cihazın ölçüm zamanına göre son değeri. */
    public Optional<Reading> latestByDevice(String deviceId) {
        return jdbc.sql(SELECT + " WHERE r.device_id = :id ORDER BY r.measured_at DESC, r.id DESC LIMIT 1")
                .param("id", deviceId)
                .query((rs, row) -> map(rs))
                .optional();
    }

    /**
     * Son KAYDEDİLEN okumalar: satır numarasına (id) göre. Geç gelen bir mesaj, eski ölçüm zamanıyla da olsa en üstte
     * görünür; "son ölçülen" değildir (ADR-0008).
     */
    public List<Reading> findLastRecorded(String deviceId, int limit) {
        Map<String, Object> params = new HashMap<>();
        String where = "";
        if (deviceId != null) {
            where = " WHERE r.device_id = :id";
            params.put("id", deviceId);
        }
        params.put("limit", limit);
        return jdbc.sql(SELECT + where + " ORDER BY r.id DESC LIMIT :limit")
                .params(params)
                .query((rs, row) -> map(rs))
                .list();
    }

    private static String deviceRange(String deviceId, Instant from, Instant to, Map<String, Object> params) {
        StringBuilder where = new StringBuilder(" WHERE r.device_id = :id");
        params.put("id", deviceId);
        if (from != null) {
            where.append(" AND r.measured_at >= :from");
            params.put("from", Limits.utc(from));
        }
        if (to != null) {
            where.append(" AND r.measured_at < :to");
            params.put("to", Limits.utc(to));
        }
        return where.toString();
    }

    private static Reading map(ResultSet rs) throws SQLException {
        return new Reading(rs.getObject(1, UUID.class), rs.getString(2), SensorType.valueOf(rs.getString(3)),
                rs.getString(4), rs.getDouble(5), rs.getObject(6, OffsetDateTime.class).toInstant(),
                rs.getObject(7, OffsetDateTime.class).toInstant());
    }
}
