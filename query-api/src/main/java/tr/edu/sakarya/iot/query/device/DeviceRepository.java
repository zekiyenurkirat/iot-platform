package tr.edu.sakarya.iot.query.device;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tr.edu.sakarya.iot.common.model.SensorType;

@Repository
public class DeviceRepository {

    private final JdbcClient jdbc;

    public DeviceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Device> findAll() {
        return jdbc.sql("SELECT device_id, sensor_type, unit, created_at FROM devices ORDER BY device_id")
                .query((rs, row) -> new Device(rs.getString(1), SensorType.valueOf(rs.getString(2)), rs.getString(3),
                        rs.getObject(4, OffsetDateTime.class).toInstant()))
                .list();
    }

    public boolean exists(String deviceId) {
        return jdbc.sql("SELECT count(*) FROM devices WHERE device_id = :id")
                .param("id", deviceId)
                .query(Long.class)
                .single() > 0;
    }
}
