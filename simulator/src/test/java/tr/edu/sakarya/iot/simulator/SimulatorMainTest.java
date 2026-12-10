package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.sakarya.iot.common.json.ReadingJson;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;

/** Uçtan uca çekirdek: parametre okuma, çalıştırma, ekran çıktısı, özet dosyası ve çıkış kodları (broker yok). */
class SimulatorMainTest {

    private static final class Result {
        final int code;
        final String out;
        final String err;

        Result(int code, String out, String err) {
            this.code = code;
            this.out = out;
            this.err = err;
        }
    }

    private static Result run(Map<String, String> env, FakePublisher publisher, String... args) {
        return run(env, publisher, simulator -> {
        }, args);
    }

    private static Result run(Map<String, String> env, FakePublisher publisher,
                              java.util.function.Consumer<Simulator> onCreated, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        String[] withPort = java.util.Arrays.stream(args).anyMatch(a -> a.startsWith("--port")) ? args
                : java.util.stream.Stream.concat(java.util.Arrays.stream(args), java.util.stream.Stream.of("--port=1883"))
                        .toArray(String[]::new);
        java.util.Map<String, String> withCredentials = new java.util.HashMap<>(java.util.Map.of("MQTT_USERNAME",
                "simulator", "MQTT_PASSWORD", "yalnizca-test", "MQTT_CA_FILE", "src/test/resources/test-ca.pem"));
        withCredentials.putAll(env);
        int code = SimulatorMain.run(withPort, withCredentials, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8), settings -> publisher, onCreated);
        return new Result(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static List<SensorReading> readings(FakePublisher publisher) {
        ReadingJson json = new ReadingJson();
        return publisher.sent.stream().map(s -> json.parse(s.payload()).reading()).toList();
    }

    // --- yardım ve parametre hataları ---

    @Test
    void yardimKullanimiYazarVe0DonerBrokerBaglantisiKurmaz() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();

        Result r = run(Map.of(), publisher, "--help");

        assertEquals(0, r.code);
        assertTrue(r.out.contains("Kullanım"));
        assertEquals(0, publisher.connectCalls.get());
    }

    @Test
    void hataliParametre2KoduVerirVeBaglanmaz() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();

        Result r = run(Map.of(), publisher, "--devices=0");

        assertEquals(2, r.code);
        assertTrue(r.err.contains("Hatalı parametreler"));
        assertEquals(0, publisher.connectCalls.get());
    }

    // --- normal çalışma ---

    @Test
    void normalCalismaOzetiYazarVe0Doner(@TempDir Path dir) throws IOException {
        FakePublisher publisher = FakePublisher.acknowledgingAll();
        Path summaryFile = dir.resolve("ozet.json");

        Result r = run(Map.of(), publisher, "--devices=6", "--rate=1000000", "--count=10", "--duplicate-rate=0.5",
                "--seed=1", "--drain-timeout=1", "--summary-file=" + summaryFile);

        assertEquals(0, r.code, r.out + r.err);
        assertTrue(r.out.contains("benzersiz gönderilen"));
        assertTrue(r.out.contains("mükerrer gönderilen"));
        assertTrue(r.out.contains("SONUÇ: TAMAM"));
        JsonNode summary = JsonMapper.builder().build().readTree(Files.readString(summaryFile));
        assertEquals(10, summary.get("uniqueSent").longValue());
        assertEquals(publisher.sent.size(), summary.get("totalSent").longValue());
        assertEquals(summary.get("totalSent").longValue(), summary.get("acknowledged").longValue());
        assertEquals(1, publisher.closeCalls.get());
    }

    // --- Seed kuralı, uçtan uca (kayıpsızlık testinin bozulmaması için) ---

    @Test
    void ayniSeedIkiCalistirmadaAyniDegerleriAmaFarkliEventIdleriUretir() {
        FakePublisher birinci = FakePublisher.acknowledgingAll();
        FakePublisher ikinci = FakePublisher.acknowledgingAll();

        run(Map.of(), birinci, "--devices=6", "--rate=1000000", "--count=50", "--seed=777", "--drain-timeout=1");
        run(Map.of(), ikinci, "--devices=6", "--rate=1000000", "--count=50", "--seed=777", "--drain-timeout=1");

        List<SensorReading> a = readings(birinci);
        List<SensorReading> b = readings(ikinci);
        assertEquals(50, a.size());
        assertEquals(a.stream().map(r -> r.deviceId() + r.sensorType() + r.value() + r.unit()).toList(),
                b.stream().map(r -> r.deviceId() + r.sensorType() + r.value() + r.unit()).toList(),
                "aynı seed aynı değerleri üretmeli");
        Set<UUID> all = new HashSet<>();
        a.forEach(r -> all.add(r.eventId()));
        b.forEach(r -> all.add(r.eventId()));
        assertEquals(100, all.size(), "iki çalıştırmada eventId'ler farklı olmalı (yoksa ikinci çalıştırma DB'de mükerrer sayılır)");
    }

    @Test
    void seedVerilmezseRastgeleSecilirVeOzettedeYazilir() {
        Result r = run(Map.of(), FakePublisher.acknowledgingAll(), "--rate=1000000", "--count=3", "--drain-timeout=1");

        assertTrue(r.out.contains("seed"), "seed özette yazılmalı ki çalışma tekrarlanabilsin");
    }

    // --- hata durumları ve çıkış kodları ---

    @Test
    void yayinHatasiOlursaOzetteGorunurVeCikisKodu1Olur() {
        FakePublisher publisher = FakePublisher.failingWhen(i -> i % 2 == 0);

        Result r = run(Map.of(), publisher, "--rate=1000000", "--count=10", "--drain-timeout=1");

        assertEquals(1, r.code);
        assertTrue(r.out.contains("SORUN VAR"));
        assertTrue(r.out.contains("ilk hata nedeni"));
        assertEquals(10, publisher.sent.size(), "hatalar yeniden denenmemeli");
    }

    @Test
    void baglantiKurulamazsaCikisKodu1VeAnlasilirMesaj() {
        FakePublisher publisher = FakePublisher.acknowledgingAll();
        publisher.connectFailure = new MqttConnectException("MQTT bağlantısı kurulamadı (tcp://localhost:1883)", null);

        Result r = run(Map.of(), publisher, "--count=3");

        assertEquals(1, r.code);
        assertTrue(r.err.contains("MQTT bağlantısı kurulamadı"));
    }

    @Test
    void ozetDosyasiYazilamazsaCikisKodu3Olur(@TempDir Path dir) throws IOException {
        // Hedef, İÇİNDE DOSYA BULUNAN bir klasör: üzerine taşınamaz (boş klasörün yerini dosya alabilirdi)
        Files.writeString(dir.resolve("dolu.txt"), "klasörü dolu yapar");
        Result r = run(Map.of(), FakePublisher.acknowledgingAll(), "--rate=1000000", "--count=3", "--drain-timeout=1",
                "--summary-file=" + dir);

        assertEquals(3, r.code, r.out + r.err);
        assertTrue(r.err.contains("Özet dosyası yazılamadı"));
    }

    // --- Ctrl+C: temiz kesilme sorun değildir, hata/onaysız varsa sorundur ---

    @Test
    void ctrlCIleTemizKesilirseYaridaKesildiYazarVeCikisKodu130Olur() {
        AtomicReference<Simulator> holder = new AtomicReference<>();
        FakePublisher publisher = new FakePublisher(i -> {
            if (i == 4) {
                holder.get().requestStop(); // 5. mesaj gönderilirken Ctrl+C
            }
            return java.util.concurrent.CompletableFuture.completedFuture(null);
        });

        Result r = run(Map.of(), publisher, holder::set, "--rate=1000000", "--count=1000", "--drain-timeout=1");

        assertEquals(130, r.code, r.out + r.err);
        assertTrue(r.out.contains("SONUÇ: YARIDA KESİLDİ"), r.out);
        assertFalse(r.out.contains("SORUN VAR"), r.out);
        assertEquals(5, publisher.sent.size(), "durdurma sonrası yeni mesaj gönderilmemeli");
    }

    @Test
    void ctrlCIleKesilipHataVarsaSorunVarVeCikisKodu1Olur() {
        AtomicReference<Simulator> holder = new AtomicReference<>();
        FakePublisher publisher = new FakePublisher(i -> {
            if (i == 4) {
                holder.get().requestStop();
            }
            return i % 2 == 0
                    ? java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("sahte"))
                    : java.util.concurrent.CompletableFuture.completedFuture(null);
        });

        Result r = run(Map.of(), publisher, holder::set, "--rate=1000000", "--count=1000", "--drain-timeout=1");

        assertEquals(1, r.code, r.out + r.err);
        assertTrue(r.out.contains("SONUÇ: SORUN VAR"), r.out);
        assertFalse(r.out.contains("SONUÇ: YARIDA KESİLDİ"), r.out);
    }

    @Test
    void ctrlCIleKesilipOnaysizVarsaSorunVarVeCikisKodu1Olur() {
        AtomicReference<Simulator> holder = new AtomicReference<>();
        FakePublisher publisher = new FakePublisher(i -> {
            if (i == 2) {
                holder.get().requestStop();
            }
            return new java.util.concurrent.CompletableFuture<>(); // hiçbiri onaylanmaz
        });

        Result r = run(Map.of(), publisher, holder::set, "--rate=1000000", "--count=1000", "--drain-timeout=1");

        assertEquals(1, r.code, r.out + r.err);
        assertTrue(r.out.contains("SONUÇ: SORUN VAR"), r.out);
    }

    // --- gizli bilgi ---

    @Test
    void parolaHicbirCiktidaGorunmezAmaYayinciyaGecer() {
        AtomicReference<MqttConnectionSettings> received = new AtomicReference<>();
        FakePublisher publisher = FakePublisher.acknowledgingAll();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = SimulatorMain.run(new String[]{"--port=1883", "--username=simulator", "--cafile=src/test/resources/test-ca.pem", "--rate=1000000", "--count=3", "--drain-timeout=1"},
                Map.of("MQTT_USERNAME", "sim", "MQTT_PASSWORD", "cokgizliparola"),
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8),
                settings -> {
                    received.set(settings);
                    return publisher;
                }, simulator -> {
                });

        assertEquals(0, code);
        assertEquals("cokgizliparola", received.get().password(), "parola yayıncıya geçmeli");
        assertFalse(out.toString(StandardCharsets.UTF_8).contains("cokgizliparola"));
        assertFalse(err.toString(StandardCharsets.UTF_8).contains("cokgizliparola"));
    }
}
