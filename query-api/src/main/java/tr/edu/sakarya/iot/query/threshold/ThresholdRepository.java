package tr.edu.sakarya.iot.query.threshold;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tr.edu.sakarya.iot.common.model.SensorType;

@Repository
public class ThresholdRepository {

    private static final String COLUMNS = "sensor_type, min_value, max_value, updated_at";

    private final JdbcClient jdbc;

    public ThresholdRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Threshold> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM thresholds ORDER BY sensor_type")
                .query((rs, row) -> map(rs))
                .list();
    }

    /** İşleme servisi yeni değeri bir sonraki toplu işlemde görür (ADR-0007). */
    public Optional<Threshold> update(SensorType type, double min, double max) {
        return jdbc.sql("UPDATE thresholds SET min_value = :min, max_value = :max, updated_at = now() "
                        + "WHERE sensor_type = :type RETURNING " + COLUMNS)
                .param("min", min)
                .param("max", max)
                .param("type", type.name())
                .query((rs, row) -> map(rs))
                .optional();
    }

    private static Threshold map(ResultSet rs) throws SQLException {
        return new Threshold(SensorType.valueOf(rs.getString(1)), rs.getDouble(2), rs.getDouble(3),
                rs.getObject(4, OffsetDateTime.class).toInstant());
    }
}
