package tr.edu.sakarya.iot.processing;

/**
 * Kafka'dan okunan bir kaydın işleme servisinin ihtiyaç duyduğu kısmı. Kafka sınıflarına bağımlılığı bu kayıtta
 * keserek iş mantığını (BatchProcessor) gerçek Kafka olmadan test edebiliriz.
 *
 * @param topic     kaynak konu
 * @param partition kaynak bölüm
 * @param offset    bölüm içindeki sıra numarası; (konu, bölüm, offset) bir mesajı benzersiz tanımlar
 * @param value     mesaj gövdesi (JSON baytları); boş (tombstone) olabilir
 */
public record InboundRecord(String topic, int partition, long offset, byte[] value) {
}
