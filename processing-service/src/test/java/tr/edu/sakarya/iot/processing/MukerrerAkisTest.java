package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.testsupport.TestKafka;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * Projenin ana iddiası, gerçek Kafka ve gerçek PostgreSQL üzerinden işleme servisinin kendi döngüsüyle: aynı
 * {@code eventId} iki kez gelince tek satır oluşur ve ek alarm üretilmez (Y2); araya başka mesajlar girip gecikse de
 * sonuç değişmez (Y3, U7 T-D1); iki servis aynı anda yarışsa da her mesaj bir kez yazılır (Y4); veritabanına yazılıp
 * offset'i kaydedilemeyen mesajlar yeniden okununca satır eklenmez (Y5).
 */
@Tag("entegrasyon")
class MukerrerAkisTest {

    private final String run = UUID.randomUUID().toString().substring(0, 8);
    private final String topic = "y2-" + run;
    private final String group = "y2-grup-" + run;

    @Test
    void ayni_event_id_iki_kez_gelince_tek_satir_ve_ek_alarm_yok() {
        TestKafka.get().createTopic(topic, 1);
        // 90 °C eşik dışıdır (V2: 10-50): ilk gelişte alarm beklenir, ikincisinde yeni alarm olmamalı
        SensorReading hot = TestData.temperature(UUID.randomUUID(), "y2-" + run, 90);
        RunningService.send(topic, List.of(hot, hot));

        try (RunningService service = new RunningService(topic, group)) {
            service.await(() -> service.stats.receivedCount() == 2, "iki mesaj işlendi");
            service.await(() -> RunningService.committed(group, topic, 0) == 2, "offset kaydedildi");

            assertEquals(1, service.stats.savedCount(), "kaydedilen");
            assertEquals(1, service.stats.duplicateCount(), "mükerrer");
            assertEquals(1, service.stats.alarmCount(), "alarm sayacı");
        }

        assertEquals(1, RunningService.count("SELECT count(*) FROM readings WHERE event_id = ?", hot.eventId()), "satır");
        assertEquals(1, RunningService.count("SELECT count(*) FROM alarms a JOIN readings r ON r.id = a.reading_id "
                + "WHERE r.event_id = ?", hot.eventId()), "alarm satırı");
        assertEquals(1, RunningService.count("SELECT count(*) FROM duplicate_events WHERE event_id = ? "
                + "AND cause = 'TEKRAR_GONDERIM'", hot.eventId()), "mükerrer kaydı");
        System.out.println("Y2 | ayni eventId x2: satir=1, alarm=1 (ek alarm 0), mukerrer=1, offset=2");
    }

    /** İlk {@code anomalies} tanesi eşik dışı (90 °C), kalanı normal okumalar. */
    private List<SensorReading> readings(int count, int anomalies) {
        List<SensorReading> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(TestData.temperature(UUID.randomUUID(), "y-" + run + "-" + (i % 3), i < anomalies ? 90 : 25));
        }
        return list;
    }

    private long rows(String device) {
        return RunningService.count("SELECT count(*) FROM readings WHERE device_id LIKE ?", device);
    }

    private long alarms(String device) {
        return RunningService.count("SELECT count(*) FROM alarms a JOIN readings r ON r.id = a.reading_id "
                + "WHERE r.device_id LIKE ?", device);
    }

    private long duplicates(String cause) {
        return RunningService.count("SELECT count(*) FROM duplicate_events WHERE topic = ? AND cause = ?", topic, cause);
    }

    @Test
    void araya_karismis_ve_gecikmeli_mukerrer_tek_satir_olur() {
        TestKafka.get().createTopic(topic, 1);
        List<SensorReading> r = readings(5, 1);   // r0 eşik dışı
        SensorReading a = r.get(0);
        SensorReading b = r.get(1);

        try (RunningService service = new RunningService(topic, group)) {
            // Elle sıralanmış: a'nın tekrarı arada başka mesajlar varken gelir
            RunningService.send(topic, List.of(a, b, r.get(2), a, r.get(3)));
            service.await(() -> service.stats.receivedCount() == 5, "ilk grup işlendi");
            // Gecikmeli tekrar: ilk grup yazılıp offset'i kaydedildikten SONRA
            service.await(() -> RunningService.committed(group, topic, 0) == 5, "ilk grubun offset'i");
            RunningService.send(topic, List.of(r.get(4), b, a));
            service.await(() -> service.stats.receivedCount() == 8, "ikinci grup işlendi");

            assertEquals(5, service.stats.savedCount(), "kaydedilen = benzersiz");
            assertEquals(3, service.stats.duplicateCount(), "mükerrer = tekrar sayısı");
        }

        assertEquals(5, rows("y-" + run + "-%"));
        assertEquals(1, alarms("y-" + run + "-%"), "a üç kez geldi, tek alarm");
        assertEquals(3, duplicates("TEKRAR_GONDERIM"));
        System.out.println("Y3 | T-D1: gonderilen=8 benzersiz=5 satir=5 mukerrer=3 alarm=1");
    }

    @Test
    void iki_servis_ayni_mesajlari_ayni_anda_isleyince_her_mesaj_bir_kez_yazilir() {
        int count = 600;
        int anomalies = 60;
        TestKafka.get().createTopic(topic, 3);

        long savedA;
        long savedB;
        try (RunningService one = new RunningService(topic, group + "-a");
             RunningService two = new RunningService(topic, group + "-b")) {
            // Mesajlar ancak iki servis de bölümlerini aldıktan SONRA gönderilir: ikisi aynı kayıtları aynı anda işlesin
            one.await(() -> RunningService.assignedPartitions(group + "-a") == 3, "birinci servis bölümlerini aldı");
            two.await(() -> RunningService.assignedPartitions(group + "-b") == 3, "ikinci servis bölümlerini aldı");
            List<SensorReading> all = readings(count, anomalies);
            for (int from = 0; from < count; from += 50) {
                RunningService.send(topic, all.subList(from, from + 50));
            }
            one.await(() -> one.stats.receivedCount() == count, "birinci servis bütün mesajları işledi");
            two.await(() -> two.stats.receivedCount() == count, "ikinci servis bütün mesajları işledi");
            savedA = one.stats.savedCount();
            savedB = two.stats.savedCount();
            assertEquals(count, savedA + savedB, "toplam kaydedilen");
            assertEquals(count, one.stats.duplicateCount() + two.stats.duplicateCount(), "toplam mükerrer");
        }

        assertEquals(count, rows("y-" + run + "-%"));
        assertEquals(anomalies, alarms("y-" + run + "-%"), "eşik dışı her mesaj için tek alarm");
        assertEquals(count, duplicates("YENIDEN_OKUMA"), "aynı Kafka konumunu ikinci kez okuyan: yeniden okuma");
        // Kimin kazandığı zamanlamaya bağlıdır; sayılır ama sınanmaz
        System.out.println("Y4 | iki servis, " + count + " mesaj: satir=" + count + " kaydedilen=" + savedA + "+" + savedB
                + " alarm=" + anomalies);
    }

    @Test
    void veritabanina_yazilip_offseti_kaydedilmeyen_mesajlar_yeniden_okununca_satir_eklemez() throws Exception {
        int count = 20;
        TestKafka.get().createTopic(topic, 1);
        RunningService.send(topic, readings(count, 2));

        // 1) Çökme penceresi: servisin tüketici ayarlarıyla oku, COMMIT et, offset'i KAYDETMEDEN kapan
        crashAfterDatabaseCommit(count);
        assertEquals(count, rows("y-" + run + "-%"), "veritabanına yazıldı");
        assertEquals(0, RunningService.committed(group, topic, 0), "offset kaydedilmedi");

        // 2) Aynı grupla servis yeniden başlar: baştan okur
        try (RunningService service = new RunningService(topic, group)) {
            service.await(() -> service.stats.receivedCount() == count, "mesajlar yeniden okundu");
            service.await(() -> RunningService.committed(group, topic, 0) == count, "offset kaydedildi");
            assertEquals(0, service.stats.savedCount(), "yeni satır yok");
            assertEquals(count, service.stats.duplicateCount(), "hepsi mükerrer");
        }

        assertEquals(count, rows("y-" + run + "-%"));
        assertEquals(2, alarms("y-" + run + "-%"), "yeni alarm yok");
        assertEquals(count, duplicates("YENIDEN_OKUMA"));
        assertEquals(0, duplicates("TEKRAR_GONDERIM"), "gönderen tekrar göndermedi");
        System.out.println("Y5 | COMMIT var, offset yok: yeniden okunan=" + count + " yeni satir=0 YENIDEN_OKUMA=" + count);
    }

    private void crashAfterDatabaseCommit(int expected) throws StoreException {
        TestPostgres db = TestPostgres.get();
        ProcessingConfig config = ProcessingConfig.fromEnv(Map.of(
                "DB_PORT", String.valueOf(db.port()), "DB_PASSWORD", db.processingPassword(),
                "KAFKA_BOOTSTRAP_SERVERS", TestKafka.get().bootstrapServers(), "PROCESSING_GROUP_ID", group)).config();
        List<InboundRecord> read = new ArrayList<>();
        try (KafkaConsumer<String, byte[]> consumer = new KafkaConsumer<>(ProcessingMain.consumerProperties(config));
             JdbcReadingStore store = new JdbcReadingStore(TestDatabase.processingSettings())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
            while (read.size() < expected && System.nanoTime() < deadline) {
                for (ConsumerRecord<String, byte[]> record : consumer.poll(Duration.ofMillis(500))) {
                    read.add(new InboundRecord(record.topic(), record.partition(), record.offset(),
                            Instant.ofEpochMilli(record.timestamp()), record.value()));
                }
            }
            assertEquals(expected, read.size(), "bütün mesajlar okundu");
            new BatchProcessor(store, new ProcessingStats(), Clock.systemUTC()).process(read);
        }
    }
}
