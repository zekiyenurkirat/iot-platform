package tr.edu.sakarya.iot.processing;

/**
 * Kafka'dan okunan bir kaydın işleme servisinin ihtiyaç duyduğu kısmı. Kafka sınıflarına bağımlılığı bu kayıtta
 * keserek iş mantığını (BatchProcessor) gerçek Kafka olmadan test edebiliriz.
 *
 * @param topic     kaynak konu
 * @param partition kaynak bölüm
 * @param offset    bölüm içindeki sıra numarası
 * @param timestamp Kafka kayıt zamanı. (konu, bölüm, offset, zaman) bir mesajı benzersiz tanımlar: konu silinip yeniden
 *                  yaratılırsa offset'ler yeniden kullanılır ama zaman farklıdır (problem notları P13)
 * @param value     mesaj gövdesi (JSON baytları); boş (tombstone) olabilir
 */
public record InboundRecord(String topic, int partition, long offset, java.time.Instant timestamp, byte[] value) {
}
