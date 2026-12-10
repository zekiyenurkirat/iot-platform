package tr.edu.sakarya.iot.query.stats;

import java.time.Instant;

/** Tablo sayımları. {@code lastRecordedAt}: son kaydedilen okumanın yazılma anı; okuma yoksa {@code null}. */
public record Totals(long readings, long devices, long alarms, long rejectedByProcessingService, Instant lastRecordedAt) {
}
