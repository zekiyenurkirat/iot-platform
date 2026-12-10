package tr.edu.sakarya.iot.query.alarm;

import java.time.Instant;
import java.util.UUID;
import tr.edu.sakarya.iot.common.model.SensorType;

/** Alarm ve onu doğuran okuma. */
public record Alarm(long id, String message, Instant createdAt, UUID eventId, String deviceId, SensorType sensorType,
                    String unit, double value, Instant measuredAt) {
}
