package tr.edu.sakarya.iot.common.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Bir sensör okuması: simülatörün ürettiği, veri alım servisinin doğrulayıp Kafka'ya yazdığı mesaj.
 *
 * <p>Alanlar, sıraları ve türleri 2. ara raporun Tablo 4.1'iyle birebir aynıdır
 * (bunu Tablo41UyumTest doğrular). Bu kayıt tek "doğruluk kaynağıdır": doğrulayıcının kabul ettiği
 * alan adları da bu bileşenlerden okunur.
 *
 * @param eventId   olayı benzersiz tanımlar; tekilleştirme anahtarıdır
 * @param deviceId  sensör kimliği (örn. sensor-001)
 * @param sensorType sensör tipi
 * @param value     ölçüm değeri (sonlu bir sayı)
 * @param unit      ölçü birimi
 * @param timestamp ölçümün alındığı an (UTC)
 */
public record SensorReading(
        UUID eventId,
        String deviceId,
        SensorType sensorType,
        double value,
        String unit,
        Instant timestamp) {

    public SensorReading {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(sensorType, "sensorType");
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(timestamp, "timestamp");
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("value sonlu bir sayı olmalı: " + value);
        }
    }
}
