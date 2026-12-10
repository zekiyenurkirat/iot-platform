package tr.edu.sakarya.iot.query.reading;

import java.time.Instant;
import java.util.UUID;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * @param measuredAt ölçümün alındığı an (sensörün saati)
 * @param receivedAt veritabanına yazıldığı an (işleme servisinin saati)
 */
public record Reading(UUID eventId, String deviceId, SensorType sensorType, String unit, double value,
                      Instant measuredAt, Instant receivedAt) {
}
