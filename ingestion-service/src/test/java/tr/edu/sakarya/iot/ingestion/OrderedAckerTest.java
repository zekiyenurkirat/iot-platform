package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.ingestion.OrderedAcker.Arrival;
import tr.edu.sakarya.iot.ingestion.OrderedAcker.Status;
import tr.edu.sakarya.iot.ingestion.OrderedAcker.Ticket;
import tr.edu.sakarya.iot.ingestion.TestSupport.ManualExecutor;
import tr.edu.sakarya.iot.ingestion.TestSupport.RecordingAckSender;

/** MQTT-4.6.0-2: PUBACK'ler geliş sırasıyla gider. Nesil sayacı: eski bağlantının tamamlaması yeni bağlantıyı etkilemez. */
class OrderedAckerTest {

    private RecordingAckSender sender;
    private IngestionStats stats;
    private OrderedAcker acker;
    private long gen;

    @BeforeEach
    void setUp() {
        sender = new RecordingAckSender();
        stats = new IngestionStats();
        acker = new OrderedAcker(sender, Runnable::run, stats);
        gen = acker.reset();
    }

    private Ticket arrive(int messageId) {
        Arrival a = acker.arrived(gen, messageId, 1);
        assertEquals(Status.NEW, a.status());
        return a.ticket();
    }

    @Test
    void sirayla_tamamlananlar_hemen_onaylanir() {
        Ticket t1 = arrive(1);
        Ticket t2 = arrive(2);

        acker.complete(t1);
        assertEquals(List.of(1), sender.ids());
        acker.complete(t2);
        assertEquals(List.of(1, 2), sender.ids());
        assertEquals(0, acker.pendingCount());
    }

    @Test
    void ters_sirada_tamamlananlar_basi_bekler_sonra_GELIS_SIRASIYLA_onaylanir() {
        Ticket t1 = arrive(11);
        Ticket t2 = arrive(12);
        Ticket t3 = arrive(13);

        acker.complete(t3);
        acker.complete(t2);
        assertEquals(List.of(), sender.ids(), "baştaki (11) bitmeden hiçbiri onaylanmamalı");
        assertEquals(3, acker.pendingCount());

        acker.complete(t1);
        assertEquals(List.of(11, 12, 13), sender.ids(), "onaylar geliş sırasıyla gitmeli");
        assertEquals(0, acker.pendingCount());
    }

    @Test
    void yalnizca_ortadaki_biterse_hicbiri_onaylanmaz() {
        arrive(1);
        Ticket t2 = arrive(2);
        arrive(3);

        acker.complete(t2);

        assertEquals(List.of(), sender.ids());
        assertEquals(3, acker.pendingCount());
    }

    @Test
    void ayni_messageId_zaten_isleniyorsa_yeni_kayit_acilmaz() {
        Ticket first = arrive(5);

        Arrival again = acker.arrived(gen, 5, 1);

        assertEquals(Status.DUPLICATE_PENDING, again.status());
        assertEquals(first, again.ticket());
        assertEquals(1, acker.pendingCount());
    }

    @Test
    void onaylandiktan_sonra_ayni_messageId_yeniden_kullanilabilir() {
        acker.complete(arrive(5));

        Arrival reuse = acker.arrived(gen, 5, 1);

        assertEquals(Status.NEW, reuse.status());
        assertEquals(1, acker.pendingCount());
    }

    @Test
    void ayni_bileti_iki_kez_tamamlamak_ikinci_onay_uretmez() {
        Ticket t1 = arrive(1);
        acker.complete(t1);
        acker.complete(t1);

        assertEquals(List.of(1), sender.ids());
    }

    // --- nesil (generation): yeniden bağlanma ---

    @Test
    void yeniden_baglaninca_kuyruk_sifirlanir_ve_atilanlar_sayilir() {
        arrive(1);
        arrive(2);

        long newGen = acker.reset();

        assertEquals(gen + 1, newGen);
        assertEquals(0, acker.pendingCount());
        assertEquals(2, stats.discardedOnResetCount());
    }

    @Test
    void ESKI_baglantidan_gec_gelen_tamamlama_yeni_baglantidaki_AYNI_numarali_mesaji_onaylamaz() {
        Ticket oldTicket = arrive(7);            // eski bağlantı, messageId 7
        long newGen = acker.reset();             // yeniden bağlanıldı
        Arrival fresh = acker.arrived(newGen, 7, 1); // yeni bağlantıda broker aynı numarayı başka mesaj için kullandı
        assertEquals(Status.NEW, fresh.status());

        acker.complete(oldTicket);               // eski Kafka onayı geç geldi

        assertEquals(List.of(), sender.ids(), "eski tamamlama yeni mesajı ONAYLAMAMALI");
        assertEquals(1, acker.pendingCount(), "yeni mesaj hâlâ bekliyor");
        assertEquals(1, stats.staleIgnoredCount());

        acker.complete(fresh.ticket());          // yeni mesajın kendi Kafka onayı
        assertEquals(1, sender.acks.size());
        assertEquals(new RecordingAckSender.Ack(newGen, 7, 1), sender.acks.get(0));
    }

    @Test
    void eski_baglantiya_ait_varis_yok_sayilir() {
        long newGen = acker.reset();

        Arrival late = acker.arrived(gen, 9, 1);   // eski nesil numarasıyla geldi

        assertEquals(Status.STALE, late.status());
        assertEquals(0, acker.pendingCount());
        assertTrue(newGen > gen);
    }

    @Test
    void onay_siraya_konduktan_sonra_baglanti_yenilenirse_onay_gonderilmez() {
        ManualExecutor manual = new ManualExecutor();
        OrderedAcker slow = new OrderedAcker(sender, manual, stats);
        long g = slow.reset();
        Ticket t = slow.arrived(g, 3, 1).ticket();

        slow.complete(t);          // onay yürütücüye sıraya kondu, henüz çalışmadı
        slow.reset();              // bu sırada bağlantı yenilendi
        manual.runAll();           // yürütücü şimdi çalıştı

        assertEquals(List.of(), sender.ids(), "eski nesle ait onay yeni bağlantıya gönderilmemeli");
    }

    @Test
    void onay_gonderimi_hata_verse_sonrakiler_gonderilir() {
        AckSenderThatFailsOnce flaky = new AckSenderThatFailsOnce();
        OrderedAcker a = new OrderedAcker(flaky, Runnable::run, new IngestionStats());
        long g = a.reset();
        Ticket t1 = a.arrived(g, 1, 1).ticket();
        Ticket t2 = a.arrived(g, 2, 1).ticket();

        a.complete(t1);
        a.complete(t2);

        assertEquals(List.of(2), flaky.delivered, "ilk onay hata verdi, ikincisi yine de gönderilmeli");
    }

    private static final class AckSenderThatFailsOnce implements AckSender {
        final java.util.ArrayList<Integer> delivered = new java.util.ArrayList<>();
        private boolean first = true;

        @Override
        public void ack(long generation, int messageId, int qos) {
            if (first) {
                first = false;
                throw new IllegalStateException("bağlantı yok (sahte)");
            }
            delivered.add(messageId);
        }
    }

    // --- boşalmayı bekleme (kapanış) ---

    @Test
    void awaitDrained_kuyruk_bossa_hemen_true_doner() {
        assertTrue(acker.awaitDrained(Duration.ofMillis(50)));
    }

    @Test
    void awaitDrained_bekleyen_varsa_sure_dolunca_false_doner() {
        arrive(1);
        assertFalse(acker.awaitDrained(Duration.ofMillis(50)));
    }

    @Test
    void awaitDrained_baska_is_parcacigi_tamamlayinca_true_doner() throws Exception {
        Ticket t = arrive(1);
        Thread completer = new Thread(() -> {
            try {
                Thread.sleep(100);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            acker.complete(t);
        });
        completer.start();

        assertTrue(acker.awaitDrained(Duration.ofSeconds(5)));
        completer.join();
    }
}
