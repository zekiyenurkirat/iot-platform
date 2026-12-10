package tr.edu.sakarya.iot.query.duplicate;

/** Mükerrerin nedeni (V5; işleme servisi yazar). */
public enum DuplicateCause {
    /** Aynı eventId başka bir Kafka konumundan geldi: sensör yeniden göndermiş ya da MQTT yeniden teslim etmiş. */
    TEKRAR_GONDERIM,
    /** Satırın geldiği Kafka konumu yeniden okundu (offset kaydedilmeden yeniden başlatma, yeni grup). */
    YENIDEN_OKUMA,
    /** Asıl satır V5'ten önce yazılmış; Kafka konumu kayıtlı değil. */
    BILINMIYOR
}
