package tr.edu.sakarya.iot.query.device;

import java.time.Instant;
import tr.edu.sakarya.iot.common.model.SensorType;

public record Device(String deviceId, SensorType sensorType, String unit, Instant createdAt) {
}
