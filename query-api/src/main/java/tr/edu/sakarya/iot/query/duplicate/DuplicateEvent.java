package tr.edu.sakarya.iot.query.duplicate;

import java.time.Instant;
import java.util.UUID;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Engellenen bir mükerrer. {@code value} ve {@code measuredAt} veritabanında duran ASIL okumanındır; konu, bölüm, offset
 * ve {@code kafkaTimestamp} engellenen mesajın Kafka konumudur.
 */
public record DuplicateEvent(UUID eventId, String deviceId, DuplicateCause cause, Instant detectedAt,
                             SensorType sensorType, String unit, double value, Instant measuredAt,
                             String topic, int partition, long offset, Instant kafkaTimestamp) {
}
