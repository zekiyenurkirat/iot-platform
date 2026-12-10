package tr.edu.sakarya.iot.query.rejected;

import java.time.Instant;

/**
 * İşleme servisinin reddettiği mesaj. {@code payload} temizlenmiş ve kısaltılmış ham gövdedir (yalnızca ADMIN görür).
 * {@code kafkaTimestamp} V5'ten önce yazılan satırlarda boştur.
 */
public record RejectedMessage(long id, String topic, int partition, long offset, Instant kafkaTimestamp, String reason,
                              String payload, Instant createdAt) {
}
