package tr.edu.sakarya.iot.query.threshold;

import java.time.Instant;
import tr.edu.sakarya.iot.common.model.SensorType;

public record Threshold(SensorType sensorType, double minValue, double maxValue, Instant updatedAt) {
}
