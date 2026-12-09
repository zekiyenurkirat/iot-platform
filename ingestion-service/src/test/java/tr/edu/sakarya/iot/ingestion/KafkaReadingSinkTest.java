package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.Partitioner;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.Cluster;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;

/** Kafka üretici ayarları (acks=all, idempotence) ve yazımın sonucu: ancak Kafka onayıyla tamamlanır. */
class KafkaReadingSinkTest {

    @Test
    void uretici_ayarlari_acks_all_ve_idempotence_acik() {
        Properties p = KafkaReadingSink.producerProperties("localhost:9092", 120_000);

        assertEquals("all", p.get("acks"));
        assertEquals("true", p.get("enable.idempotence"));
        assertEquals("5", p.get("max.in.flight.requests.per.connection"), "idempotence için en çok 5");
        assertEquals("localhost:9092", p.get("bootstrap.servers"));
        assertEquals(StringSerializer.class.getName(), p.get("key.serializer"));
        assertEquals(StringSerializer.class.getName(), p.get("value.serializer"));
    }

    @Test
    void teslim_suresi_istek_zaman_asimindan_buyuk_olacak_sekilde_ayarlanir() {
        for (long delivery : new long[] {5_000, 15_000, 30_000, 120_000}) {
            Properties p = KafkaReadingSink.producerProperties("x:9092", delivery);
            long request = Long.parseLong(p.getProperty("request.timeout.ms"));
            long linger = Long.parseLong(p.getProperty("linger.ms"));

            assertEquals(Long.toString(delivery), p.get("delivery.timeout.ms"));
            assertTrue(delivery >= request + linger, "delivery.timeout.ms >= request.timeout.ms + linger.ms olmalı: " + delivery);
            assertTrue(request <= 30_000);
        }
    }

    @Test
    void send_dogru_konu_anahtar_ve_degerle_kaydi_yazar() {
        MockProducer<String, String> mock = new MockProducer<>(false, new FirstPartitioner(), new StringSerializer(), new StringSerializer());
        KafkaReadingSink sink = new KafkaReadingSink(mock, "sensor.readings");

        sink.send("sensor-001", "{\"x\":1}");

        assertEquals(1, mock.history().size());
        ProducerRecord<String, String> record = mock.history().get(0);
        assertEquals("sensor.readings", record.topic());
        assertEquals("sensor-001", record.key());
        assertEquals("{\"x\":1}", record.value());
    }

    @Test
    void sonuc_ancak_Kafka_onayiyla_tamamlanir() {
        MockProducer<String, String> mock = new MockProducer<>(false, new FirstPartitioner(), new StringSerializer(), new StringSerializer());
        KafkaReadingSink sink = new KafkaReadingSink(mock, "t");

        CompletableFuture<Void> f = sink.send("k", "v");
        assertFalse(f.isDone(), "Kafka onaylamadan sonuç tamamlanmamalı");

        mock.completeNext();

        assertTrue(f.isDone() && !f.isCompletedExceptionally());
    }

    @Test
    void Kafka_hatasi_sonucu_istisnayla_bitirir() {
        MockProducer<String, String> mock = new MockProducer<>(false, new FirstPartitioner(), new StringSerializer(), new StringSerializer());
        KafkaReadingSink sink = new KafkaReadingSink(mock, "t");

        CompletableFuture<Void> f = sink.send("k", "v");
        mock.errorNext(new RuntimeException("broker yok (sahte)"));

        assertTrue(f.isCompletedExceptionally());
    }

    /** MockProducer bölüm seçimi için bir bölümleyici ister; testte hep 0. */
    private static final class FirstPartitioner implements Partitioner {
        @Override
        public int partition(String topic, Object key, byte[] keyBytes, Object value, byte[] valueBytes, Cluster cluster) {
            return 0;
        }

        @Override
        public void close() {
        }

        @Override
        public void configure(Map<String, ?> configs) {
        }
    }
}
