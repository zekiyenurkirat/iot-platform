package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.model.SensorType;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;
import tr.edu.sakarya.iot.testsupport.TestMosquitto;

/**
 * Y7: veri alım servisinin gerçek alıcısı ve doğrulayıcısı, gerçek Mosquitto ile (TLS, parola, ACL). Yalnızca Kafka
 * yazımı testin denetimindedir; böylece "Kafka onaylamadan MQTT onayı yok" kuralı gerçek broker üzerinde sınanır.
 */
@Tag("entegrasyon")
class GercekBrokerTest {

    private static final long WAIT_SECONDS = 30;

    /** Kafka'nın yerine geçer: her gönderimin sonucunu test belirler. */
    private static final class ControlledSink implements ReadingSink {
        final BlockingQueue<String> received = new LinkedBlockingQueue<>();
        private final Supplier<CompletableFuture<Void>> outcome;

        ControlledSink(Supplier<CompletableFuture<Void>> outcome) {
            this.outcome = outcome;
        }

        @Override
        public CompletableFuture<Void> send(String key, String value) {
            received.add(value);
            return outcome.get();
        }

        String next() throws InterruptedException {
            return received.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }

    /** IngestionMain'deki kurulumun aynısı (Kafka yerine {@link ControlledSink}). */
    private static final class Service implements AutoCloseable {
        private final MqttReceiver receiver;

        Service(String run, ReadingSink sink) {
            TestMosquitto broker = TestMosquitto.get();
            IngestionConfig.ParseResult parsed = IngestionConfig.fromEnv(Map.of(
                    "MQTT_HOST", "127.0.0.1", "MQTT_PORT", String.valueOf(broker.port()),
                    "MQTT_USERNAME", "ingestion", "MQTT_PASSWORD", broker.ingestionPassword(),
                    "MQTT_CA_FILE", broker.caFile().toString(),
                    "MQTT_CLIENT_ID", "test-" + run, "MQTT_TOPIC_FILTER", "sensors/y7-" + run + "/#"));
            if (!parsed.ok()) {
                throw new IllegalStateException(parsed.errors().toString());
            }
            IngestionStats stats = new IngestionStats();
            Executor direct = Runnable::run;
            AtomicReference<MqttReceiver> reference = new AtomicReference<>();
            OrderedAcker acker = new OrderedAcker((generation, id, qos) -> reference.get().ack(generation, id, qos),
                    direct, stats);
            receiver = new MqttReceiver(parsed.config(), acker, stats);
            reference.set(receiver);
            receiver.start(new Ingestor(new InboundValidator(parsed.config().maxPayloadBytes()), sink, acker, stats,
                    receiver));
        }

        @Override
        public void close() {
            receiver.stop(Duration.ofSeconds(10));
        }
    }

    private static MqttClient client(String username, String password) throws MqttException {
        TestMosquitto broker = TestMosquitto.get();
        MqttConnectionSettings settings = new MqttConnectionSettings("127.0.0.1", broker.port(), username, password,
                broker.caFile());
        MqttClient client = new MqttClient(settings.serverUri(), "t-" + UUID.randomUUID().toString().substring(0, 12),
                new MemoryPersistence());
        MqttConnectOptions options = MqttReceiver.connectOptions(settings);
        options.setCleanSession(true);
        client.connect(options);
        return client;
    }

    private static MqttClient simulator() throws MqttException {
        return client("simulator", TestMosquitto.get().simulatorPassword());
    }

    /** Geçerli bir okumayı QoS 1 ile yayımlar (broker onaylayınca döner) ve gövdesini döndürür. */
    private static String publish(MqttClient publisher, String run) throws MqttException {
        String device = "y7-" + run;
        String body = new ReadingJson().toJson(new SensorReading(UUID.randomUUID(), device, SensorType.TEMPERATURE, 21,
                "C", Instant.parse("2000-01-01T00:00:00Z")));
        publisher.publish("sensors/" + device + "/" + SensorType.TEMPERATURE, body.getBytes(StandardCharsets.UTF_8), 1, false);
        return body;
    }

    private static String run() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** Abonelik hazır olana kadar deneme mesajı yollar (alıcı arka planda bağlanır). */
    private static void waitUntilSubscribed(MqttClient publisher, String run, ControlledSink sink) throws Exception {
        for (int attempt = 0; attempt < 60; attempt++) {
            publish(publisher, run);
            if (sink.received.poll(500, TimeUnit.MILLISECONDS) != null) {
                while (sink.received.poll(500, TimeUnit.MILLISECONDS) != null) {
                    // fazladan deneme mesajlarını boşalt
                }
                return;
            }
        }
        throw new AssertionError("alıcı abone olamadı");
    }

    @Test
    void kafka_onaylamadan_mqtt_onayi_verilmez_ve_mesaj_yeniden_iletilir() throws Exception {
        String run = run();
        AtomicReference<Boolean> kafkaUp = new AtomicReference<>(true);
        ControlledSink hanging = new ControlledSink(() -> kafkaUp.get()
                ? CompletableFuture.completedFuture(null) : new CompletableFuture<>());   // ikincisi hiç tamamlanmaz
        MqttClient publisher = simulator();
        String body;
        try (Service service = new Service(run, hanging)) {
            waitUntilSubscribed(publisher, run, hanging);
            kafkaUp.set(false);
            body = publish(publisher, run);
            assertEquals(body, hanging.next(), "mesaj servise geldi ama Kafka onayı yok");
        }

        ControlledSink working = new ControlledSink(() -> CompletableFuture.completedFuture(null));
        try (Service restarted = new Service(run, working)) {
            assertEquals(body, working.next(), "onaylanmamış mesaj aynı oturuma yeniden iletildi");
        }

        ControlledSink third = new ControlledSink(() -> CompletableFuture.completedFuture(null));
        try (Service again = new Service(run, third)) {
            assertNull(third.received.poll(3, TimeUnit.SECONDS), "onaylanan mesaj bir daha gelmez");
        }
        publisher.disconnect();
        publisher.close();
        System.out.println("Y7 | Kafka onayi yokken PUBACK yok: yeniden baslatmada ayni mesaj yeniden geldi, onaydan sonra gelmedi");
    }

    @Test
    void kafka_yazimi_basarisiz_olunca_baglanti_yenilenir_ve_mesaj_tekrar_gelir() throws Exception {
        String run = run();
        BlockingQueue<Boolean> failNext = new LinkedBlockingQueue<>();
        ControlledSink sink = new ControlledSink(() -> failNext.poll() == null
                ? CompletableFuture.completedFuture(null)
                : CompletableFuture.failedFuture(new IllegalStateException("Kafka yazılamadı (test)")));
        MqttClient publisher = simulator();
        try (Service service = new Service(run, sink)) {
            waitUntilSubscribed(publisher, run, sink);
            failNext.add(true);
            String body = publish(publisher, run);

            assertEquals(body, sink.next(), "ilk teslim: Kafka hata veriyor");
            assertEquals(body, sink.next(), "bağlantı yenilendi, aynı mesaj yeniden geldi");
        }
        publisher.disconnect();
        publisher.close();
        System.out.println("Y7 | Kafka hatasinda baglanti yenilendi ve ayni mesaj yeniden iletildi");
    }

    @Test
    void servis_kapaliyken_yayimlanan_mesajlar_oturumda_bekler() throws Exception {
        String run = run();
        ControlledSink first = new ControlledSink(() -> CompletableFuture.completedFuture(null));
        MqttClient publisher = simulator();
        try (Service service = new Service(run, first)) {
            waitUntilSubscribed(publisher, run, first);
        }
        String body = publish(publisher, run);   // servis kapalı

        ControlledSink second = new ControlledSink(() -> CompletableFuture.completedFuture(null));
        try (Service restarted = new Service(run, second)) {
            assertEquals(body, second.next(), "kalıcı oturum + QoS 1 abonelik: mesaj beklemiş");
        }
        publisher.disconnect();
        publisher.close();
        System.out.println("Y7 | servis kapaliyken yayimlanan QoS 1 mesaj, yeniden baslatinca geldi");
    }

    @Test
    void yanlis_parola_reddedilir_ve_alim_kullanicisi_yayimlayamaz() throws Exception {
        String run = run();
        assertThrows(MqttException.class, () -> client("simulator", "yanlis-parola-123"));

        ControlledSink sink = new ControlledSink(() -> CompletableFuture.completedFuture(null));
        MqttClient publisher = simulator();
        MqttClient intruder = client("ingestion", TestMosquitto.get().ingestionPassword());
        try (Service service = new Service(run, sink)) {
            waitUntilSubscribed(publisher, run, sink);
            publish(intruder, run);   // MQTT 3.1.1'de broker hata döndürmez; mesaj yalnızca dağıtılmaz

            assertNull(sink.received.poll(3, TimeUnit.SECONDS), "ACL: ingestion yazamaz");
            publish(publisher, run);
            assertNotNull(sink.next(), "yetkili yayıncının mesajı hâlâ geliyor");
        }
        intruder.disconnect();
        intruder.close();
        publisher.disconnect();
        publisher.close();
        System.out.println("Y7 | yanlis parola reddedildi; ingestion kullanicisinin yayini dagitilmadi");
    }
}
