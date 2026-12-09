package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.kafka.clients.consumer.CommitFailedException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.WakeupException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;

/**
 * Döngünün en önemli kuralı: offset, veritabanı COMMIT'inden SONRA kaydedilir; hata olursa hiç kaydedilmez.
 * Kafka yerine kafka-clients'in MockConsumer'ı kullanılır.
 */
class ProcessingLoopTest {

    private static final String TOPIC = "sensor.readings";
    private static final TopicPartition P0 = new TopicPartition(TOPIC, 0);
    private static final TopicPartition P1 = new TopicPartition(TOPIC, 1);

    /** MockConsumer + olay kaydı: ne zaman durduruldu/devam ettirildi, offset kaydedildiğinde veritabanında ne vardı. */
    static final class TestConsumer extends MockConsumer<String, byte[]> {
        final List<String> events = new ArrayList<>();
        final Map<TopicPartition, Long> lastCommitted = new HashMap<>();
        final Queue<RuntimeException> commitFailures = new ArrayDeque<>();
        Supplier<String> probe = () -> "";
        Runnable afterCommit = () -> { };

        TestConsumer() {
            super("earliest");
        }

        @Override
        public synchronized void commitSync(Map<TopicPartition, OffsetAndMetadata> offsets) {
            RuntimeException failure = commitFailures.poll();
            if (failure != null) {
                events.add("commit-hata");
                throw failure;
            }
            events.add("commit[" + probe.get() + "]");
            offsets.forEach((tp, o) -> lastCommitted.put(tp, o.offset()));
            super.commitSync(offsets);
            afterCommit.run();
        }

        @Override
        public synchronized void pause(Collection<TopicPartition> partitions) {
            events.add("pause");
            super.pause(partitions);
        }

        @Override
        public synchronized void resume(Collection<TopicPartition> partitions) {
            events.add("resume");
            super.resume(partitions);
        }
    }

    private TestConsumer consumer;
    private FakeStore store;
    private ProcessingStats stats;
    private ProcessingLoop loop;

    @BeforeEach
    void setUp() {
        consumer = new TestConsumer();
        store = new FakeStore();
        stats = new ProcessingStats();
        BatchProcessor processor = new BatchProcessor(store, stats, new TestData.TickingClock());
        loop = new ProcessingLoop(consumer, processor, stats, TOPIC, Duration.ofMillis(10), 1, 4);
        consumer.probe = () -> "satır=" + store.readingCount();
        consumer.afterCommit = loop::stop;   // ilk başarılı offset kaydından sonra döngüyü bitir
    }

    private void assign(TopicPartition... partitions) {
        consumer.schedulePollTask(() -> {
            consumer.rebalance(List.of(partitions));
            Map<TopicPartition, Long> begin = new HashMap<>();
            for (TopicPartition tp : partitions) {
                begin.put(tp, 0L);
            }
            consumer.updateBeginningOffsets(begin);
        });
    }

    private void add(TopicPartition tp, long offset, SensorReading reading) {
        consumer.schedulePollTask(() -> consumer.addRecord(new ConsumerRecord<>(TOPIC, tp.partition(), offset, null,
                new ReadingJson().toJson(reading).getBytes(StandardCharsets.UTF_8))));
    }

    private static SensorReading reading(double value) {
        return TestData.temperature(UUID.randomUUID(), "sensor-001", value);
    }

    @Test
    void offset_yalnizca_veritabani_yazimi_bittikten_sonra_kaydedilir() throws Exception {
        assign(P0);
        add(P0, 0, reading(20));

        loop.run();

        // commit olayı satır=1 görür: offset kaydedildiği anda satır veritabanında zaten vardı
        assertEquals(List.of("commit[satır=1]"), consumer.events);
        assertEquals(1, store.readingCount());
        assertEquals(1L, consumer.lastCommitted.get(P0), "bir sonraki okunacak offset = son offset + 1");
    }

    @Test
    void kaydedilen_offset_her_bolum_icin_son_offset_arti_bir_dir() throws Exception {
        assign(P0, P1);
        consumer.schedulePollTask(() -> {
            consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 0L, null, bytes(reading(20))));
            consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 1L, null, bytes(reading(21))));
            consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 2L, null, bytes(reading(22))));
            consumer.addRecord(new ConsumerRecord<>(TOPIC, 1, 0L, null, bytes(reading(23))));
        });

        loop.run();

        assertEquals(4, store.readingCount());
        assertEquals(3L, consumer.lastCommitted.get(P0));
        assertEquals(1L, consumer.lastCommitted.get(P1));
    }

    private static byte[] bytes(SensorReading r) {
        return new ReadingJson().toJson(r).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void gecici_veritabani_hatasinda_offset_kaydedilmez_bolumler_durdurulur_sonra_ayni_grup_islenir() throws Exception {
        store.transientFailuresBeforeWork = 3;
        assign(P0);
        // iki kayıt TEK poll'da gelir (aynı grup); bekleme poll'ları yeni görev tüketmesin
        consumer.schedulePollTask(() -> {
            consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 0L, null, bytes(reading(20))));
            consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 1L, null, bytes(reading(21))));
        });

        loop.run();

        assertEquals(2, store.readingCount(), "veritabanı gelince grup yine de işlendi");
        assertTrue(consumer.events.contains("pause"), "beklerken bölümler durduruldu: " + consumer.events);
        assertTrue(consumer.events.contains("resume"));
        // tek bir offset kaydı var ve veritabanı yazımından sonra
        assertEquals(1, consumer.events.stream().filter(e -> e.startsWith("commit")).count());
        assertEquals("commit[satır=2]", consumer.events.get(consumer.events.size() - 1));
        assertEquals(3, stats.errorCount());
        assertEquals(2L, consumer.lastCommitted.get(P0));
    }

    @Test
    void kurtarilamaz_hata_servisi_durdurur_ve_offset_kaydedilmez() {
        UUID bad = UUID.randomUUID();
        store.fatalEvents.add(bad);
        assign(P0);
        consumer.schedulePollTask(() -> consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 0L, null,
                bytes(TestData.temperature(bad, "sensor-001", 20)))));

        StoreException e = assertThrows(StoreException.class, () -> loop.run());

        assertEquals(StoreException.Kind.FATAL, e.kind());
        assertTrue(consumer.lastCommitted.isEmpty(), "hiç offset kaydedilmedi");
        assertTrue(consumer.closed(), "tüketici kapatıldı");
    }

    @Test
    void bekleme_sirasinda_durdurma_istenirse_islenmemis_grubun_offseti_kaydedilmez() throws Exception {
        store.transientFailuresBeforeWork = 1_000;   // veritabanı hiç gelmiyor
        assign(P0);
        add(P0, 0, reading(20));
        consumer.schedulePollTask(loop::stop);       // bekleme poll'ları sırasında durdurma isteği

        loop.run();

        assertEquals(0, store.readingCount());
        assertTrue(consumer.lastCommitted.isEmpty());
    }

    @Test
    void offset_kaydi_basarisiz_olursa_servis_durmaz_sonraki_basarili_kayit_kapsar() throws Exception {
        consumer.commitFailures.add(new CommitFailedException());
        int[] commits = {0};
        consumer.afterCommit = () -> {
            if (++commits[0] == 1) {
                loop.stop();
            }
        };
        assign(P0);
        add(P0, 0, reading(20));
        add(P0, 1, reading(21));

        loop.run();

        assertEquals(2, store.readingCount());
        assertEquals(1, stats.commitFailureCount());
        assertEquals(2L, consumer.lastCommitted.get(P0), "ikinci başarılı kayıt ilk grubu da kapsar");
    }

    @Test
    void zaman_asimi_gibi_gecici_kafka_hatasi_servisi_durdurmaz() throws Exception {
        consumer.commitFailures.add(new TimeoutException("sahte zaman aşımı"));
        assign(P0);
        add(P0, 0, reading(20));
        add(P0, 1, reading(21));

        loop.run();

        assertEquals(1, stats.commitFailureCount());
        assertEquals(2, store.readingCount());
    }

    @Test
    void offset_kaydi_sirasinda_uyandirma_gelirse_bir_kez_daha_denenir() throws Exception {
        consumer.commitFailures.add(new WakeupException());
        assign(P0);
        add(P0, 0, reading(20));

        loop.run();

        assertEquals(1L, consumer.lastCommitted.get(P0), "kapanış isteği veritabanına yazılmış grubun offset'ini kaybettirmez");
        assertEquals(1, stats.offsetCommitCount());
    }

    @Test
    void islenecek_kayit_yoksa_hicbir_sey_kaydedilmez() throws Exception {
        assign(P0);
        consumer.schedulePollTask(() -> { });
        consumer.schedulePollTask(loop::stop);

        loop.run();

        assertTrue(consumer.lastCommitted.isEmpty());
        assertFalse(consumer.events.stream().anyMatch(e -> e.startsWith("commit")));
        assertEquals(0, stats.offsetCommitCount());
    }
}
