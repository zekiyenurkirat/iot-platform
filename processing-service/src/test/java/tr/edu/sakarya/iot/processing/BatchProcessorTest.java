package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tr.edu.sakarya.iot.processing.TestData.record;
import static tr.edu.sakarya.iot.processing.TestData.reading;
import static tr.edu.sakarya.iot.processing.TestData.temperature;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorType;

/** Çekirdek kurallar: mükerrer, alarm, ret, işlem bütünlüğü, sayaçlar, zaman. Gerçek veritabanı yok: FakeStore. */
class BatchProcessorTest {

    private FakeStore store;
    private ProcessingStats stats;
    private BatchProcessor processor;

    @BeforeEach
    void setUp() {
        store = new FakeStore();
        stats = new ProcessingStats();
        processor = new BatchProcessor(store, stats, new TestData.TickingClock());
    }

    private static UUID id() {
        return UUID.randomUUID();
    }

    private void assertBalanced() {
        assertEquals(stats.receivedCount(), stats.savedCount() + stats.duplicateCount() + stats.rejectedCount()
                        + stats.rejectedAlreadyRecordedCount(),
                "alınan = kaydedilen + mükerrer + reddedilen + zaten kayıtlı ret");
    }

    // ---------- temel akış ----------

    @Test
    void benzersiz_mesajlar_satir_olur_ve_cihaz_kaydedilir() throws Exception {
        processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)),
                record(1, temperature(id(), "sensor-002", 21)),
                record(2, temperature(id(), "sensor-001", 22))));

        assertEquals(3, store.readingCount());
        assertEquals(Set.of("sensor-001", "sensor-002"), store.devices().keySet());
        assertEquals(3, stats.savedCount());
        assertEquals(0, stats.duplicateCount());
        assertEquals(0, stats.alarmCount());
        assertBalanced();
    }

    @Test
    void ayni_event_id_ayni_grupta_iki_kez_gelirse_tek_satir_olur() throws Exception {
        UUID same = id();

        processor.process(List.of(
                record(0, temperature(same, "sensor-001", 20)),
                record(1, temperature(id(), "sensor-001", 21)),
                record(2, temperature(same, "sensor-001", 20))));

        assertEquals(2, store.readingCount());
        assertEquals(2, stats.savedCount());
        assertEquals(1, stats.duplicateCount());
        assertBalanced();
    }

    @Test
    void ayni_event_id_sonraki_grupta_gelirse_de_tek_satir_olur() throws Exception {
        UUID same = id();
        processor.process(List.of(record(0, temperature(same, "sensor-001", 20))));

        processor.process(List.of(record(1, temperature(id(), "sensor-001", 21)), record(2, temperature(same, "sensor-001", 20))));

        assertEquals(2, store.readingCount());
        assertEquals(1, stats.duplicateCount());
        assertBalanced();
    }

    // ---------- alarm ----------

    @Test
    void esik_disi_deger_tam_bir_alarm_uretir() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 72.5))));

        assertEquals(1, store.alarmCount());
        assertEquals("deger 72.5 ust esik 50.0 uzerinde (TEMPERATURE)", store.alarms().get(0).message());
        assertEquals(1, stats.alarmCount());
    }

    @Test
    void esik_disindaki_mesaj_mukerrer_gelirse_ikinci_alarm_uretilmez() throws Exception {
        UUID same = id();

        processor.process(List.of(record(0, temperature(same, "sensor-001", 90))));
        processor.process(List.of(record(1, temperature(same, "sensor-001", 90)), record(2, temperature(same, "sensor-001", 90))));

        assertEquals(1, store.readingCount());
        assertEquals(1, store.alarmCount(), "mükerrer için yeni alarm yok");
        assertEquals(1, stats.alarmCount());
        assertEquals(2, stats.duplicateCount());
    }

    @Test
    void sinirdaki_deger_alarm_uretmez_hemen_otesi_uretir() throws Exception {
        processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 50.0)),
                record(1, temperature(id(), "sensor-001", 10.0)),
                record(2, temperature(id(), "sensor-001", 50.01)),
                record(3, temperature(id(), "sensor-001", 9.99))));

        assertEquals(2, store.alarmCount());
    }

    @Test
    void her_sensor_tipi_kendi_esigine_gore_degerlendirilir() throws Exception {
        processor.process(List.of(
                record(0, reading(id(), "h-1", SensorType.HUMIDITY, 85)),      // üst eşik 80 → alarm
                record(1, reading(id(), "v-1", SensorType.VIBRATION, 5)),      // 0..10 içinde
                record(2, reading(id(), "v-2", SensorType.VIBRATION, 10.5)))); // üst eşik 10 → alarm

        assertEquals(2, store.alarmCount());
    }

    @Test
    void esikler_her_toplu_islemin_basinda_yeniden_okunur() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 55))));   // 55 > 50 → alarm
        assertEquals(1, store.alarmCount());

        store.thresholds.put(SensorType.TEMPERATURE, new Threshold(10, 60));           // eşik değişti (U8: PUT)
        processor.process(List.of(record(1, temperature(id(), "sensor-001", 55))));   // artık normal

        assertEquals(1, store.alarmCount(), "yeni eşik sonraki grupta geçerli");
        assertEquals(2, store.thresholdReads, "her grupta bir kez okunur");
    }

    @Test
    void eski_okumalarin_alarmi_esik_degisince_geriye_donuk_yeniden_hesaplanmaz() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 55))));
        store.thresholds.put(SensorType.TEMPERATURE, new Threshold(10, 60));

        processor.process(List.of(record(1, temperature(id(), "sensor-001", 20))));

        assertEquals(1, store.alarmCount(), "eski alarm silinmez");
    }

    // ---------- reddedilen mesajlar ----------

    @Test
    void bozuk_mesaj_rejected_messages_a_yazilir_digerleri_kaydedilir() throws Exception {
        processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)),
                TestData.rawRecord(1, "{bozuk json"),
                record(2, temperature(id(), "sensor-001", 21))));

        assertEquals(2, store.readingCount());
        assertEquals(Set.of("sensor.readings/0/1"), store.rejected().keySet());
        assertEquals(1, stats.rejectedCount());
        assertEquals(2, stats.savedCount());
        assertBalanced();
    }

    @Test
    void ayni_bozuk_mesaj_yeniden_okunursa_rejected_messages_te_tek_satir_kalir() throws Exception {
        List<InboundRecord> batch = List.of(TestData.rawRecord(5, "{bozuk"));

        processor.process(batch);
        processor.process(batch);

        assertEquals(1, store.rejected().size());
        assertEquals(1, stats.rejectedCount(), "yalnızca tabloya eklenen sayılır");
        assertEquals(1, stats.rejectedAlreadyRecordedCount(), "ikinci okuma ayrı sayaçta");
        assertBalanced();
    }

    /** Testin yazdığı log satırlarını döndürür (slf4j-simple her satırda o anki System.out'a yazar). */
    private static String loglariYakala(LogUreten islem) throws Exception {
        PrintStream eski = System.out;
        ByteArrayOutputStream tampon = new ByteArrayOutputStream();
        System.setOut(new PrintStream(tampon, true, StandardCharsets.UTF_8));
        try {
            islem.calistir();
        } finally {
            System.setOut(eski);
        }
        return tampon.toString(StandardCharsets.UTF_8);
    }

    private interface LogUreten {
        void calistir() throws Exception;
    }

    @Test
    void tabloya_eklenmeyen_ret_icin_log_yazildi_demez() throws Exception {
        List<InboundRecord> batch = List.of(TestData.rawRecord(7, "{bozuk"));

        String ilk = loglariYakala(() -> processor.process(batch));
        String ikinci = loglariYakala(() -> processor.process(batch));

        assertTrue(ilk.contains("rejected_messages'a yazıldı"), ilk);
        assertFalse(ilk.contains("EKLENMEDİ"), ilk);
        assertTrue(ikinci.contains("zaten kayıtlıydı, EKLENMEDİ"), ikinci);
        assertFalse(ikinci.contains("a yazıldı"), ikinci);
        assertTrue(ikinci.contains("sensor.readings/0/7"), "konum logda görünmeli: " + ikinci);
        assertTrue(ikinci.contains("{bozuk"), "gövde logda görünmeli (tek kayıt bu olabilir): " + ikinci);
    }

    @Test
    void veri_hatasi_yolunda_da_eklenmeyen_ret_ayri_sayilir() throws Exception {
        UUID poison = id();
        store.poisonEvents.add(poison);
        List<InboundRecord> batch = List.of(record(3, temperature(poison, "sensor-001", 20)));

        processor.process(batch);
        String ikinci = loglariYakala(() -> processor.process(batch));

        assertEquals(1, store.rejected().size());
        assertEquals(1, stats.rejectedCount());
        assertEquals(1, stats.rejectedAlreadyRecordedCount());
        assertTrue(ikinci.contains("EKLENMEDİ"), ikinci);
        assertBalanced();
    }

    @Test
    void cihaz_tipi_kayitli_tiple_celisirse_mesaj_reddedilir() throws Exception {
        store.registerDevice("sensor-001", SensorType.HUMIDITY);

        processor.process(List.of(record(0, temperature(id(), "sensor-001", 20))));

        assertEquals(0, store.readingCount());
        assertEquals(1, store.rejected().size());
        assertTrue(store.rejected().values().iterator().next().contains("HUMIDITY"));
        assertEquals(1, stats.rejectedCount());
    }

    @Test
    void ayni_grupta_ayni_cihaz_iki_farkli_tiple_gelirse_ikincisi_reddedilir() throws Exception {
        processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)),
                record(1, reading(id(), "sensor-001", SensorType.HUMIDITY, 40))));

        assertEquals(1, store.readingCount());
        assertEquals(1, stats.rejectedCount());
    }

    @Test
    void onbellekteki_cihazla_tip_celismesi_veritabanina_gitmeden_yakalanir() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 20))));

        processor.process(List.of(record(1, reading(id(), "sensor-001", SensorType.HUMIDITY, 40))));

        assertEquals(1, store.readingCount());
        assertEquals(1, stats.rejectedCount());
        assertEquals(1, store.ensureDeviceCalls, "ikinci mesaj için cihaz sorgusu yapılmadı");
    }

    // ---------- cihaz önbelleği ----------

    @Test
    void bilinen_cihaz_icin_her_mesajda_veritabanina_gidilmez() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 20)), record(1, temperature(id(), "sensor-001", 21))));
        processor.process(List.of(record(2, temperature(id(), "sensor-001", 22))));

        assertEquals(1, store.ensureDeviceCalls);
    }

    @Test
    void hatadan_sonra_cihaz_onbellegi_temizlenir_ve_cihaz_yeniden_kaydedilir() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 20))));
        store.transientFailuresBeforeWork = 1;
        assertThrows(StoreException.class, () -> processor.process(List.of(record(1, temperature(id(), "sensor-001", 21)))));

        processor.process(List.of(record(1, temperature(id(), "sensor-001", 21))));

        assertEquals(2, store.ensureDeviceCalls, "hata sonrası cihaz yeniden doğrulandı");
    }

    @Test
    void geri_alinan_islemdeki_cihaz_onbellege_girmez() throws Exception {
        store.transientFailuresAtCommit = 1;   // iş çalışır, COMMIT başarısız: cihaz kaydı GERİ ALINDI
        assertThrows(StoreException.class, () -> processor.process(List.of(record(0, temperature(id(), "sensor-009", 20)))));
        assertEquals(0, store.devices().size());

        processor.process(List.of(record(0, temperature(id(), "sensor-009", 20))));

        assertEquals(1, store.devices().size(), "cihaz bu kez gerçekten kaydedildi");
        assertEquals(1, store.readingCount());
    }

    // ---------- işlem bütünlüğü ve hata yönetimi ----------

    @Test
    void gecici_hata_istisna_olarak_yukari_gider_hicbir_sey_kaydedilmez_ve_sayac_artmaz() {
        store.transientFailuresAtCommit = 1;

        StoreException e = assertThrows(StoreException.class, () -> processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)), record(1, temperature(id(), "sensor-001", 90)))));

        assertEquals(StoreException.Kind.TRANSIENT, e.kind());
        assertEquals(0, store.readingCount());
        assertEquals(0, store.alarmCount());
        assertEquals(0, stats.receivedCount());
        assertEquals(0, stats.savedCount());
        assertEquals(0, stats.alarmCount());
        assertEquals(1, stats.errorCount());
    }

    @Test
    void gecici_hatadan_sonra_ayni_grup_yeniden_denenince_bir_kez_sayilir() throws Exception {
        List<InboundRecord> batch = List.of(record(0, temperature(id(), "sensor-001", 20)), record(1, temperature(id(), "sensor-001", 21)));
        store.transientFailuresBeforeWork = 2;

        assertThrows(StoreException.class, () -> processor.process(batch));
        assertThrows(StoreException.class, () -> processor.process(batch));
        processor.process(batch);

        assertEquals(2, store.readingCount());
        assertEquals(2, stats.receivedCount());
        assertEquals(2, stats.savedCount());
        assertEquals(2, stats.errorCount());
        assertBalanced();
    }

    @Test
    void veri_hatasi_olursa_grup_geri_alinir_kayitlar_tek_tek_islenir_ve_sorunlu_kayit_reddedilir() throws Exception {
        UUID poison = id();
        store.poisonEvents.add(poison);

        processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)),
                record(1, temperature(poison, "sensor-001", 21)),
                record(2, temperature(id(), "sensor-001", 90))));

        assertEquals(2, store.readingCount(), "sağlam iki kayıt kaydedildi");
        assertEquals(1, store.alarmCount());
        assertEquals(1, store.rejected().size());
        assertTrue(store.rejected().keySet().contains("sensor.readings/0/1"));
        assertTrue(store.rejected().values().iterator().next().startsWith("veritabani hatasi"));
        assertEquals(3, stats.receivedCount());
        assertEquals(2, stats.savedCount());
        assertEquals(1, stats.rejectedCount());
        assertEquals(1, stats.fallbackCount());
        assertBalanced();
    }

    @Test
    void veri_hatasi_olan_grup_yarim_kalmaz_ilk_deneme_tamamen_geri_alinir() throws Exception {
        UUID poison = id();
        store.poisonEvents.add(poison);
        int before = store.committedTransactions;

        // sağlam kayıt, zehirli kayıttan ÖNCE: ilk (toplu) deneme onu yazar ama geri alınır; sonra tek tek yeniden yazılır
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 20)), record(1, temperature(poison, "sensor-001", 21))));

        assertEquals(1, store.readingCount(), "sağlam kayıt yalnızca BİR kez var");
        assertEquals(2, store.committedTransactions - before,
                "toplu deneme geri alındı; sonra sağlam kayıt kendi işleminde, zehirli kayıt reddetme işleminde COMMIT edildi");
    }

    @Test
    void kurtarilamaz_hata_yukari_gider_ve_hicbir_sey_kaydedilmez() {
        UUID bad = id();
        store.fatalEvents.add(bad);

        StoreException e = assertThrows(StoreException.class, () -> processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)), record(1, temperature(bad, "sensor-001", 21)))));

        assertEquals(StoreException.Kind.FATAL, e.kind());
        assertEquals(0, store.readingCount());
        assertEquals(0, stats.fallbackCount(), "FATAL hatada kayıt kayıt ayrıştırma denenmez");
    }

    // ---------- zaman ----------

    @Test
    void her_satir_kendi_yazilma_anini_alir_toplu_islemin_baslangic_ani_degil() throws Exception {
        processor.process(List.of(
                record(0, temperature(id(), "sensor-001", 20)),
                record(1, temperature(id(), "sensor-001", 21)),
                record(2, temperature(id(), "sensor-001", 22))));

        Set<Instant> receivedTimes = new HashSet<>();
        for (FakeStore.Row row : store.readingsInOrder()) {
            assertNotNull(row.receivedAt());
            receivedTimes.add(row.receivedAt());
        }
        assertEquals(3, receivedTimes.size(), "üç satır, üç ayrı received_at");
        List<FakeStore.Row> rows = store.readingsInOrder();
        assertTrue(rows.get(0).receivedAt().isBefore(rows.get(1).receivedAt()));
        assertTrue(rows.get(1).receivedAt().isBefore(rows.get(2).receivedAt()));
    }

    @Test
    void measured_at_mesajdaki_zamandir_received_at_den_bagimsiz() throws Exception {
        UUID e = id();

        processor.process(List.of(record(0, temperature(e, "sensor-001", 20))));

        assertEquals(TestData.MEASURED, store.readingOf(e).measuredAt());
        assertFalse(store.readingOf(e).receivedAt().equals(store.readingOf(e).measuredAt()));
    }

    // ---------- sayaç değişmezi ----------

    @Test
    void karisik_yukte_sayac_degismezi_korunur() throws Exception {
        UUID dup = id();
        processor.process(List.of(
                record(0, temperature(dup, "sensor-001", 20)),
                record(1, temperature(id(), "sensor-002", 99)),
                TestData.rawRecord(2, "çöp"),
                record(3, temperature(dup, "sensor-001", 20)),
                record(4, reading(id(), "sensor-003", SensorType.HUMIDITY, 5))));

        assertEquals(5, stats.receivedCount());
        assertEquals(3, stats.savedCount());
        assertEquals(1, stats.duplicateCount());
        assertEquals(1, stats.rejectedCount());
        assertEquals(2, stats.alarmCount());
        assertBalanced();
    }

    // ---------- engellenen mükerrer kayıtları (V5) ----------

    @Test
    void reddedilen_mesaj_icin_de_yeniden_yaratilan_konunun_ayni_konumu_ayri_satirdir() throws Exception {
        InboundRecord first = TestData.rawRecord(5, "{bozuk");
        InboundRecord recreated = new InboundRecord(first.topic(), first.partition(), first.offset(),
                first.timestamp().plusSeconds(3600), first.value());

        processor.process(List.of(first));
        processor.process(List.of(first));       // yeniden okuma: eklenmez
        processor.process(List.of(recreated));   // aynı konum, farklı Kafka zamanı: eklenir

        assertEquals(2, store.rejectedRows());
        assertEquals(2, stats.rejectedCount());
        assertEquals(1, stats.rejectedAlreadyRecordedCount());
    }

    private List<String> causes() {
        return store.duplicates().stream().map(FakeStore.Duplicate::cause).toList();
    }

    @Test
    void ayni_event_id_baska_konumdan_gelirse_tekrar_gonderim_kaydedilir() throws Exception {
        UUID same = id();

        processor.process(List.of(record(0, temperature(same, "sensor-001", 20)), record(1, temperature(same, "sensor-001", 20))));
        processor.process(List.of(record(2, temperature(same, "sensor-001", 20))));

        assertEquals(1, store.readingCount());
        assertEquals(List.of("TEKRAR_GONDERIM", "TEKRAR_GONDERIM"), causes());
        assertEquals(List.of(1L, 2L), store.duplicates().stream().map(FakeStore.Duplicate::offset).toList());
        assertEquals(2, stats.duplicateCount());
    }

    @Test
    void ayni_konum_yeniden_okunursa_yeniden_okuma_olarak_bir_kez_kaydedilir() throws Exception {
        List<InboundRecord> batch = List.of(record(0, temperature(id(), "sensor-001", 20)));

        processor.process(batch);
        processor.process(batch);   // offset kaydedilmeden yeniden okuma
        processor.process(batch);

        assertEquals(List.of("YENIDEN_OKUMA"), causes(), "aynı Kafka konumu iki kez işlense de tek satır");
        assertEquals(2, stats.duplicateCount(), "sayaç her engellemeyi sayar");
    }

    @Test
    void tekrar_gonderilmis_mesaj_yeniden_okunursa_ikinci_kayit_olusmaz() throws Exception {
        UUID same = id();
        List<InboundRecord> batch = List.of(record(0, temperature(same, "sensor-001", 20)),
                record(1, temperature(same, "sensor-001", 20)));

        processor.process(batch);
        processor.process(batch);

        assertEquals(List.of("TEKRAR_GONDERIM", "YENIDEN_OKUMA"), causes(), "konum 1 tekrar gönderim, konum 0 yeniden okuma");
    }

    @Test
    void konu_yeniden_yaratilip_ayni_konum_kullanilirsa_yeni_kayit_olusur() throws Exception {
        UUID same = id();
        Instant later = TestData.KAFKA_TIME.plusSeconds(3600);

        processor.process(List.of(record(0, temperature(same, "sensor-001", 20))));
        processor.process(List.of(record(0, later, temperature(same, "sensor-001", 20))));   // aynı konum, farklı Kafka zamanı

        assertEquals(List.of("TEKRAR_GONDERIM"), causes(), "yeniden okuma değil: zaman farklı (P13)");
    }

    @Test
    void asil_satirin_konumu_kayitli_degilse_neden_bilinmiyor() throws Exception {
        UUID same = id();
        processor.process(List.of(record(0, temperature(same, "sensor-001", 20))));
        store.forgetSource(same);

        processor.process(List.of(record(1, temperature(same, "sensor-001", 20))));

        assertEquals(List.of("BILINMIYOR"), causes());
    }

    @Test
    void yeni_satir_icin_mukerrer_kaydi_olusmaz() throws Exception {
        processor.process(List.of(record(0, temperature(id(), "sensor-001", 20))));

        assertTrue(store.duplicates().isEmpty());
    }

    @Test
    void mukerrer_kaydi_yazilamazsa_tum_islem_geri_alinir() throws Exception {
        UUID same = id();
        store.failDuplicateWrites = true;
        List<InboundRecord> batch = List.of(record(0, temperature(same, "sensor-001", 20)),
                record(1, temperature(same, "sensor-001", 20)));

        assertThrows(StoreException.class, () -> processor.process(batch));

        assertEquals(0, store.readingCount(), "okuma ve mükerrer kaydı aynı işlemde");
        assertTrue(store.duplicates().isEmpty());
        assertEquals(0, stats.savedCount());

        store.failDuplicateWrites = false;
        processor.process(batch);
        assertEquals(List.of("TEKRAR_GONDERIM"), causes());
    }

    @Test
    void veri_hatasi_yolunda_da_mukerrer_kaydedilir() throws Exception {
        UUID same = id();
        UUID poison = id();
        store.poisonEvents.add(poison);

        processor.process(List.of(record(0, temperature(same, "sensor-001", 20)), record(1, temperature(same, "sensor-001", 20)),
                record(2, temperature(poison, "sensor-001", 21))));

        assertEquals(1, store.readingCount());
        assertEquals(List.of("TEKRAR_GONDERIM"), causes());
        assertEquals(1, store.rejected().size());
    }
}
