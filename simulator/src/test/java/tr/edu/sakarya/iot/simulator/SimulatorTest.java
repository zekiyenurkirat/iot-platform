package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;

/** Ana döngü: sahte yayıncı ve sahte saatle, broker olmadan sayaçları, mükerrer davranışını ve hata politikasını sınar. */
class SimulatorTest {

    private static final ReadingJson JSON = new ReadingJson();
    private static final Pattern TOPIC = Pattern.compile("sensors/sensor-\\d{3}/(TEMPERATURE|HUMIDITY|VIBRATION)");

    private static SimulatorConfig config(int devices, long count, double duplicateRate, double anomalyRate,
                                          Duration drain) {
        return new SimulatorConfig(new MqttConnectionSettings("localhost", 1883, null, null, null), devices, 1_000_000,
                count, duplicateRate, anomalyRate, 1L, null, drain);
    }

    private static Simulator simulator(SimulatorConfig cfg, long seed, FakePublisher publisher) {
        FakeClock clock = new FakeClock(); // hız beklemesi gerçek zaman harcamasın
        return new Simulator(cfg, seed, DeviceCatalog.of(cfg.devices()),
                ReadingGenerator.create(seed, cfg.anomalyRate()),
                new DuplicatePolicy(cfg.duplicateRate(), new Random(seed + 1)),
                publisher, new Pacer(cfg.rate(), clock.nano(), clock.sleeper()), new SimulatorStats(),
                System::nanoTime);
    }

    private static SensorReading parse(FakePublisher.Sent sent) {
        var result = JSON.parse(sent.payload());
        assertTrue(result.isValid(), () -> sent.payload() + " -> " + result.errors());
        return result.reading();
    }

    // --- konu, sayaçlar, geçerlilik ---

    @Test
    void benzersizMesajSayisiKadarGonderilirKonuBicimiVeIcerikDogrudur() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();

        RunSummary summary = simulator(config(6, 30, 0, 0, Duration.ofSeconds(1)), 1, publisher).run();

        assertEquals(30, publisher.sent.size());
        for (FakePublisher.Sent sent : publisher.sent) {
            assertTrue(TOPIC.matcher(sent.topic()).matches(), sent.topic());
            SensorReading reading = parse(sent);
            assertEquals("sensors/" + reading.deviceId() + "/" + reading.sensorType().name(), sent.topic(),
                    "konu, mesajın cihaz ve tipiyle aynı olmalı");
        }
        assertEquals(30, summary.uniqueSent());
        assertEquals(0, summary.duplicateSent());
        assertEquals(30, summary.acknowledged());
        assertEquals(0, summary.failed());
        assertEquals(0, summary.unconfirmed());
        assertTrue(summary.isClean());
        assertEquals(RunSummary.Outcome.COMPLETED, summary.outcome());
    }

    @Test
    void baglanirVeHerDurumdaKapanir() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();

        simulator(config(3, 5, 0, 0, Duration.ofSeconds(1)), 1, publisher).run();

        assertEquals(1, publisher.connectCalls.get());
        assertEquals(1, publisher.closeCalls.get());
    }

    // --- mükerrer ---

    @Test
    void mukerrerOrani1IkenHerMesajAyniEventIdVeAyniIcerikleTekrarlanir() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();

        RunSummary summary = simulator(config(4, 20, 1.0, 0, Duration.ofSeconds(1)), 1, publisher).run();

        assertEquals(40, publisher.sent.size());
        Set<java.util.UUID> eventIds = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            FakePublisher.Sent original = publisher.sent.get(2 * i);
            FakePublisher.Sent copy = publisher.sent.get(2 * i + 1);
            assertEquals(original.payload(), copy.payload(), "mükerrer, orijinalin BİREBİR aynısı olmalı");
            assertEquals(original.topic(), copy.topic());
            assertEquals(parse(original).eventId(), parse(copy).eventId(), "eventId değişmemeli");
            eventIds.add(parse(original).eventId());
        }
        assertEquals(20, eventIds.size(), "20 farklı olay, her biri iki kez gönderildi");
        assertEquals(20, summary.uniqueSent());
        assertEquals(20, summary.duplicateSent());
        assertEquals(40, summary.totalSent());
    }

    @Test
    void mukerrerOrani0IkenHicMukerrerGonderilmez() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();

        RunSummary summary = simulator(config(4, 50, 0.0, 0, Duration.ofSeconds(1)), 1, publisher).run();

        assertEquals(0, summary.duplicateSent());
        Set<java.util.UUID> ids = new HashSet<>();
        publisher.sent.forEach(s -> ids.add(parse(s).eventId()));
        assertEquals(50, ids.size(), "tüm mesajların eventId'si farklı olmalı");
    }

    @Test
    void mukerrerOraniDegisinceUretilenBenzersizDegerlerDegismez() {
        FakePublisher oransiz = FakePublisher.acknowledgingAll();
        FakePublisher oranli = FakePublisher.acknowledgingAll();

        simulator(config(6, 100, 0.0, 0, Duration.ofSeconds(1)), 42, oransiz).run();
        simulator(config(6, 100, 0.5, 0, Duration.ofSeconds(1)), 42, oranli).run();

        List<Double> a = oransiz.sent.stream().map(s -> parse(s).value()).toList();
        List<Double> b = oranli.sent.stream().map(SimulatorTest::parse)
                .filter(distinctByEventId(new HashSet<>())).map(SensorReading::value).toList();
        assertEquals(a, b, "mükerrer oranı değerleri etkilememeli (ayrı rastgele akış)");
    }

    private static java.util.function.Predicate<SensorReading> distinctByEventId(Set<java.util.UUID> seen) {
        return r -> seen.add(r.eventId());
    }

    // --- hata politikası: yeniden deneme YOK ---

    @Test
    void yayinHatasiYenidenDenenmezHataSayacinaEklenir() {
        FakePublisher publisher = FakePublisher.failingWhen(i -> i % 3 == 2); // her 3. yayın hata verir

        RunSummary summary = simulator(config(3, 30, 0, 0, Duration.ofSeconds(1)), 1, publisher).run();

        assertEquals(30, publisher.sent.size(), "hata alan mesaj yeniden gönderilmemeli: tam 30 yayın çağrısı olmalı");
        assertEquals(10, summary.failed());
        assertEquals(20, summary.acknowledged());
        assertEquals(0, summary.unconfirmed());
        assertNotNull(summary.firstFailure());
        assertTrue(summary.firstFailure().contains("sahte hata"));
        assertFalse(summary.isClean(), "hata varsa çalışma temiz sayılmaz (çıkış kodu 1)");
    }

    @Test
    void hataYoksaIlkHataNedeniBostur() {
        RunSummary summary = simulator(config(3, 10, 0, 0, Duration.ofSeconds(1)), 1,
                FakePublisher.acknowledgingAll()).run();

        assertNull(summary.firstFailure());
    }

    @Test
    void toplamGonderilenHerZamanOnaylananArtiHataArtiOnaysizdir() {
        FakePublisher publisher = FakePublisher.failingWhen(i -> i % 4 == 0);

        RunSummary summary = simulator(config(5, 40, 0.5, 0, Duration.ofSeconds(1)), 3, publisher).run();

        assertEquals(summary.totalSent(), summary.acknowledged() + summary.failed() + summary.unconfirmed());
        assertEquals(publisher.sent.size(), summary.totalSent());
    }

    // --- kapanışta onay bekleme ---

    @Test
    void onayGelmeyenMesajlarZamanSiniriSonrasiOnaysizSayilir() {
        FakePublisher publisher = FakePublisher.neverAcknowledging();

        long start = System.nanoTime();
        RunSummary summary = simulator(config(2, 5, 0, 0, Duration.ofMillis(80)), 1, publisher).run();
        long waitedMillis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(5, summary.uniqueSent());
        assertEquals(0, summary.acknowledged());
        assertEquals(0, summary.failed());
        assertEquals(5, summary.unconfirmed());
        assertFalse(summary.isClean());
        assertTrue(waitedMillis >= 70, "zaman sınırı kadar beklenmeli: " + waitedMillis + " ms");
        assertTrue(waitedMillis < 5000, "sonsuza kadar beklememeli: " + waitedMillis + " ms");
    }

    @Test
    void sonradanGelenOnaylarBeklemeSirasindaSayilir() {
        // Onaylar hemen gelmez, bekleme süresi içinde arka planda gelir: hepsi "onaylanan" olarak sayılmalı.
        java.util.concurrent.ConcurrentLinkedQueue<java.util.concurrent.CompletableFuture<Void>> pending =
                new java.util.concurrent.ConcurrentLinkedQueue<>();
        FakePublisher publisher = new FakePublisher(i -> {
            var future = new java.util.concurrent.CompletableFuture<Void>();
            pending.add(future);
            return future;
        });
        Thread acker = new Thread(() -> {
            try {
                Thread.sleep(40);
            } catch (InterruptedException ignored) {
                return;
            }
            pending.forEach(f -> f.complete(null));
        });
        acker.start();

        RunSummary summary = simulator(config(2, 8, 0, 0, Duration.ofSeconds(5)), 1, publisher).run();

        assertEquals(8, summary.acknowledged());
        assertEquals(0, summary.unconfirmed());
        assertTrue(summary.isClean());
    }

    // --- Ctrl+C benzeri durdurma ve bağlantı kopması ---

    @Test
    void durdurmaIstendigindeUretimBirakilirOzetYineDondurulur() {
        AtomicReference<Simulator> holder = new AtomicReference<>();
        FakePublisher publisher = new FakePublisher(i -> {
            if (i == 10) {
                holder.get().requestStop(); // 11. mesaj gönderilirken Ctrl+C
            }
            return java.util.concurrent.CompletableFuture.completedFuture(null);
        });
        Simulator simulator = simulator(config(3, 1000, 0, 0, Duration.ofSeconds(1)), 1, publisher);
        holder.set(simulator);

        RunSummary summary = simulator.run();

        assertEquals(RunSummary.Outcome.INTERRUPTED, summary.outcome());
        assertEquals(11, summary.uniqueSent(), "durdurma istendiği andan sonra yeni mesaj üretilmemeli");
        assertEquals(11, summary.acknowledged(), "havadaki mesajların onayı yine beklenmeli");
        assertFalse(summary.isClean());
        assertEquals(1, publisher.closeCalls.get());
    }

    @Test
    void baglantiKoparsaUretimDurur() {
        FakePublisher[] holder = new FakePublisher[1];
        holder[0] = new FakePublisher(i -> {
            if (i == 5) {
                holder[0].connected = false; // 6. mesajdan sonra bağlantı koptu
            }
            return java.util.concurrent.CompletableFuture.completedFuture(null);
        });

        RunSummary summary = simulator(config(3, 1000, 0, 0, Duration.ofSeconds(1)), 1, holder[0]).run();

        assertEquals(RunSummary.Outcome.CONNECTION_LOST, summary.outcome());
        assertEquals(6, summary.uniqueSent());
        assertFalse(summary.isClean());
    }

    @Test
    void baglantiKurulamazsaIstisnaYayilirVeKapatilir() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();
        publisher.connectFailure = new MqttConnectException("bağlanılamadı", null);

        org.junit.jupiter.api.Assertions.assertThrows(MqttConnectException.class,
                () -> simulator(config(3, 5, 0, 0, Duration.ofSeconds(1)), 1, publisher).run());
        assertEquals(0, publisher.sent.size());
    }
}
