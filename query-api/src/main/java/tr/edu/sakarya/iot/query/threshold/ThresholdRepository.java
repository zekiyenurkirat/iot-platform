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

    /**
     * Eşiği günceller ve eski sınırları da döndürür. Eski satır aynı SQL ifadesinde {@code FOR UPDATE} ile kilitlenerek
     * okunur: aynı anda başka bir güncelleme varsa onun bitmesi beklenir ve "eski" değer onun yazdığı değer olur.
     * İşleme servisi yeni değeri bir sonraki toplu işlemde görür (ADR-0007).
     */
    public Optional<ThresholdChange> update(SensorType type, double min, double max) {
        return jdbc.sql("UPDATE thresholds t SET min_value = :min, max_value = :max, updated_at = now() "
                        + "FROM (SELECT sensor_type, min_value, max_value FROM thresholds WHERE sensor_type = :type "
                        + "FOR UPDATE) old "
                        + "WHERE t.sensor_type = old.sensor_type "
                        + "RETURNING t.sensor_type, t.min_value, t.max_value, t.updated_at, old.min_value, old.max_value")
                .param("min", min)
                .param("max", max)
                .param("type", type.name())
                .query((rs, row) -> new ThresholdChange(rs.getDouble(5), rs.getDouble(6), map(rs)))
                .optional();
    }

    private static Threshold map(ResultSet rs) throws SQLException {
        return new Threshold(SensorType.valueOf(rs.getString(1)), rs.getDouble(2), rs.getDouble(3),
                rs.getObject(4, OffsetDateTime.class).toInstant());
    }
}
