package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tr.edu.sakarya.iot.ingestion.TestSupport.bytes;
import static tr.edu.sakarya.iot.ingestion.TestSupport.topic;
import static tr.edu.sakarya.iot.ingestion.TestSupport.validJson;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.ingestion.TestSupport.FakeSink;
import tr.edu.sakarya.iot.ingestion.TestSupport.RecordingAckSender;
import tr.edu.sakarya.iot.ingestion.TestSupport.RecordingResetRequester;

/** Projenin kayıpsızlık kuralı: MQTT onayı Kafka onayından SONRA; geçersiz mesaj onaylanır; Kafka hatasında onay YOK. */
class IngestorTest {

    private RecordingAckSender sender;
    private FakeSink sink;
    private RecordingResetRequester resets;
    private IngestionStats stats;
    private OrderedAcker acker;
    private Ingestor ingestor;
    private long gen;

    @BeforeEach
    void setUp() {
        sender = new RecordingAckSender();
        sink = new FakeSink();
        resets = new RecordingResetRequester();
        stats = new IngestionStats();
        acker = new OrderedAcker(sender, Runnable::run, stats);
        gen = acker.reset();
        ingestor = new Ingestor(new InboundValidator(4096), sink, acker, stats, resets);
    }

    private void deliver(int messageId, String deviceId, SensorType type) {
        ingestor.onMessage(gen, topic(deviceId, type), bytes(validJson(deviceId, type)), messageId, 1);
    }

    @Test
    void gecerli_mesaj_Kafkaya_deviceId_anahtariyla_yazilir_ve_Kafka_onaylamadan_ONAYLANMAZ() {
        deliver(1, "sensor-001", SensorType.TEMPERATURE);

        assertEquals(1, sink.sent.size());
        assertEquals("sensor-001", sink.sent.get(0).key());
        assertEquals(List.of(), sender.ids(), "Kafka henüz onaylamadı: MQTT onayı gitmemeli");
        assertEquals(1, acker.pendingCount());

        sink.succeed(0);

        assertEquals(List.of(1), sender.ids(), "Kafka onayından sonra MQTT onayı gitmeli");
        assertEquals(1, stats.kafkaWrittenCount());
        assertEquals(1, stats.receivedCount());
    }

    @Test
    void Kafka_onaylari_ters_sirada_gelse_bile_MQTT_onaylari_gelis_sirasiyla_gider() {
        deliver(1, "sensor-001", SensorType.TEMPERATURE);
        deliver(2, "sensor-002", SensorType.HUMIDITY);
        deliver(3, "sensor-003", SensorType.VIBRATION);

        sink.succeed(2);
        sink.succeed(1);
        assertEquals(List.of(), sender.ids());
        sink.succeed(0);

        assertEquals(List.of(1, 2, 3), sender.ids());
    }

    @Test
    void gecersiz_mesaj_Kafkaya_yazilmaz_loglanir_sayilir_ve_ONAYLANIR() {
        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE), bytes("{bozuk json"), 1, 1);

        assertEquals(0, sink.sent.size(), "geçersiz mesaj Kafka'ya yazılmamalı");
        assertEquals(1, stats.rejectedCount());
        assertEquals(List.of(1), sender.ids(), "geçersiz mesaj onaylanmalı (yoksa her bağlanışta tekrar gelir)");
        assertEquals(0, acker.pendingCount());
    }

    @Test
    void bilinmeyen_alanli_mesaj_reddedilir_ve_onaylanir() {
        String extra = validJson("sensor-001", SensorType.TEMPERATURE).replace("}", ",\"ekstra\":1}");

        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE), bytes(extra), 4, 1);

        assertEquals(0, sink.sent.size());
        assertEquals(1, stats.rejectedCount());
        assertEquals(List.of(4), sender.ids());
    }

    @Test
    void konu_ile_govde_uyusmazsa_reddedilir_ve_onaylanir() {
        ingestor.onMessage(gen, topic("sensor-999", SensorType.TEMPERATURE),
                bytes(validJson("sensor-001", SensorType.TEMPERATURE)), 6, 1);

        assertEquals(0, sink.sent.size());
        assertEquals(1, stats.rejectedCount());
        assertEquals(List.of(6), sender.ids());
    }

    @Test
    void cok_buyuk_mesaj_reddedilir_ve_onaylanir() {
        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE), new byte[5000], 8, 1);

        assertEquals(0, sink.sent.size());
        assertEquals(1, stats.rejectedCount());
        assertEquals(List.of(8), sender.ids());
    }

    @Test
    void gecersiz_mesajin_onayi_oncesindeki_gecerli_mesaj_bitene_kadar_BEKLER() {
        deliver(1, "sensor-001", SensorType.TEMPERATURE);                        // geçerli, Kafka bekliyor
        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE), bytes("bozuk"), 2, 1); // geçersiz

        assertEquals(List.of(), sender.ids(), "sıra: 1 bitmeden 2 onaylanamaz (MQTT-4.6.0-2)");

        sink.succeed(0);

        assertEquals(List.of(1, 2), sender.ids());
    }

    @Test
    void Kafka_hatasinda_mesaj_ONAYLANMAZ_ve_baglanti_yenilenmesi_istenir() {
        deliver(1, "sensor-001", SensorType.TEMPERATURE);

        sink.fail(0);

        assertEquals(List.of(), sender.ids(), "Kafka yazamadıysa MQTT onayı verilmemeli");
        assertEquals(1, acker.pendingCount(), "mesaj hâlâ onay bekliyor (broker yeniden yollayacak)");
        assertEquals(1, stats.kafkaFailedCount());
        assertEquals(List.of(gen), resets.requests);
    }

    @Test
    void Kafka_send_senkron_istisna_atarsa_da_ONAYLANMAZ_ve_yenileme_istenir() {
        sink.throwOnSend = new IllegalStateException("üretici kapalı (sahte)");

        deliver(1, "sensor-001", SensorType.TEMPERATURE);

        assertEquals(List.of(), sender.ids());
        assertEquals(1, stats.kafkaFailedCount());
        assertEquals(List.of(gen), resets.requests);
    }

    @Test
    void ESKI_baglantiya_ait_Kafka_hatasi_yeni_baglantiyi_yenileme_istegi_uretmez() {
        deliver(1, "sensor-001", SensorType.TEMPERATURE);
        long newGen = acker.reset();   // bu sırada bağlantı yenilendi

        sink.fail(0);                  // eski mesajın hatası geç geldi

        assertEquals(List.of(), resets.requests, "eski nesle ait hata yeni bağlantıyı koparmamalı");
        assertEquals(1, stats.kafkaFailedCount());
        assertEquals(0, acker.pendingCount());
        assertTrue(newGen > gen);
    }

    @Test
    void ESKI_baglantidan_gec_gelen_Kafka_basarisi_yeni_baglantidaki_ayni_numarali_mesaji_onaylamaz() {
        deliver(7, "sensor-001", SensorType.TEMPERATURE);          // eski bağlantı, messageId 7
        long newGen = acker.reset();                                // yeniden bağlanıldı
        ingestor.onMessage(newGen, topic("sensor-002", SensorType.HUMIDITY),
                bytes(validJson("sensor-002", SensorType.HUMIDITY)), 7, 1); // aynı numara, başka mesaj

        sink.succeed(0);                                            // eski mesajın Kafka onayı geç geldi

        assertEquals(List.of(), sender.ids(), "eski onay yeni mesajı onaylamamalı");
        assertEquals(1, acker.pendingCount());

        sink.succeed(1);                                            // yeni mesajın kendi onayı

        assertEquals(1, sender.acks.size());
        assertEquals(newGen, sender.acks.get(0).generation());
    }

    @Test
    void eski_nesilden_gelen_mesaj_yok_sayilir_Kafkaya_yazilmaz() {
        long newGen = acker.reset();

        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE),
                bytes(validJson("sensor-001", SensorType.TEMPERATURE)), 1, 1);

        assertEquals(0, sink.sent.size());
        assertEquals(0, stats.receivedCount());
        assertTrue(newGen > gen);
    }

    @Test
    void ayni_messageId_zaten_isleniyorsa_ikinci_kez_Kafkaya_yazilmaz() {
        deliver(1, "sensor-001", SensorType.TEMPERATURE);
        deliver(1, "sensor-001", SensorType.TEMPERATURE);

        assertEquals(1, sink.sent.size());
        assertEquals(1, stats.receivedCount());
    }

    @Test
    void beklenmeyen_dogrulama_hatasinda_mesaj_ONAYLANMAZ_sessizce_kaybolmaz() {
        ingestor.onMessage(gen, null, bytes("x"), 1, 1);   // null konu: doğrulayıcıda beklenmeyen hata

        assertEquals(List.of(), sender.ids());
        assertEquals(1, stats.processingErrorCount());
        assertEquals(List.of(gen), resets.requests);
        assertEquals(0, stats.rejectedCount(), "bu bir ret değil, kod hatası: mesaj onaylanıp atılmamalı");
    }

    // --- QoS 0: onayı yoktur, sıralı onay kuyruğuna girmez ---

    @Test
    void qos0_gecerli_mesaj_Kafkaya_yazilir_ama_onay_uretilmez() {
        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE),
                bytes(validJson("sensor-001", SensorType.TEMPERATURE)), 0, 0);
        ingestor.onMessage(gen, topic("sensor-002", SensorType.HUMIDITY),
                bytes(validJson("sensor-002", SensorType.HUMIDITY)), 0, 0);   // aynı messageId 0: "mükerrer" sayılmamalı

        assertEquals(2, sink.sent.size());
        sink.succeed(0);
        sink.succeed(1);

        assertEquals(List.of(), sender.ids());
        assertEquals(2, stats.kafkaWrittenCount());
        assertEquals(0, acker.pendingCount());
    }

    @Test
    void qos0_Kafka_hatasi_sayilir_ama_baglanti_yenilenmez() {
        ingestor.onMessage(gen, topic("sensor-001", SensorType.TEMPERATURE),
                bytes(validJson("sensor-001", SensorType.TEMPERATURE)), 0, 0);

        sink.fail(0);

        assertEquals(1, stats.kafkaFailedCount());
        assertEquals(List.of(), resets.requests, "yeniden bağlanmak QoS 0 mesajı geri getirmez");
    }
}
