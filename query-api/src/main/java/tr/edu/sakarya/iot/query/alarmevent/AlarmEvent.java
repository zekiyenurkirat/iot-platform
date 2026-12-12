package tr.edu.sakarya.iot.query.alarmevent;

import java.time.Instant;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Bir cihazın art arda gelen (ölçüm zamanına göre) eşik dışı okumaları. {@code minValue} ve {@code maxValue} olaydaki
 * okumaların en düşük ve en yüksek değeridir; {@code endedAt} olayı kapatan ilk eşik içi okumanın ölçüm zamanıdır
 * (olay sürüyorsa {@code null}).
 */
public record AlarmEvent(String deviceId, SensorType sensorType, String unit, Instant startedAt, Instant lastSeenAt,
                         Instant endedAt, double minValue, double maxValue, long readingCount, AlarmEventStatus status) {
}
