package tr.edu.sakarya.iot.simulator;

import java.io.IOException;
import java.io.PrintStream;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;

/**
 * Giriş noktası: parametreleri okur, parçaları birleştirir, çalıştırır, özeti yazar.
 *
 * <p>Çıkış kodu: 0 tamam, 1 hata / onaysız mesaj / bağlantı sorunu, 2 hatalı parametre, 3 özet dosyası yazılamadı,
 * 130 Ctrl+C ile kesildi (hata ve onaysız mesaj yoksa).
 */
public final class SimulatorMain {

    private SimulatorMain() {
    }

    public static void main(String[] args) {
        // Konsol çıktısı kodlaması ZORLANMAZ: Java 21'in kendi stdout.encoding değeri (konsolun kod sayfası) kullanılır,
        // böylece varsayılan Windows PowerShell'de ek ayar gerekmeden Türkçe karakterler doğru görünür.
        // (UTF-8 zorlamak, konsol kod sayfası UTF-8 değilken yazıyı bozuyordu: ADR-0003.) Özet DOSYASI ise UTF-8'dir.
        PrintStream out = System.out;
        PrintStream err = System.err;

        // Ctrl+C: üretimi durdur, ana iş parçacığının özeti yazmasını bekle (kanca yoksa JVM özet yazılmadan kapanırdı).
        Thread mainThread = Thread.currentThread();
        AtomicReference<Simulator> current = new AtomicReference<>();
        Thread hook = new Thread(() -> {
            Simulator simulator = current.get();
            if (simulator != null) {
                simulator.requestStop();
                try {
                    mainThread.join(120_000);
                } catch (InterruptedException ignored) {
                    // kapanış sürüyor
                }
            }
        }, "ctrl-c-ozet");
        Runtime.getRuntime().addShutdownHook(hook);

        int code = run(args, System.getenv(), out, err, PahoMessagePublisher::new, current::set);

        out.flush();
        err.flush();
        // halt: kanca zaten özeti bekledi; System.exit kanca ile birbirini bekleyip kilitlenebilir.
        Runtime.getRuntime().halt(code);
    }

    /** Test edilebilir çekirdek: yayıncı ve ortam dışarıdan verilir, çıkış kodu döndürülür. */
    static int run(String[] args, Map<String, String> env, PrintStream out, PrintStream err,
                   Function<MqttConnectionSettings, MessagePublisher> publisherFactory,
                   Consumer<Simulator> onCreated) {
        SimulatorConfig.ParseResult parsed = SimulatorConfig.parse(args, env);
        if (parsed.helpRequested()) {
            out.print(SimulatorConfig.usage());
            return 0;
        }
        if (!parsed.errors().isEmpty()) {
            err.println("Hatalı parametreler:");
            parsed.errors().forEach(e -> err.println(" - " + e));
            err.println("Yardım için: --help");
            return 2;
        }

        SimulatorConfig config = parsed.config();
        // Seed verilmediyse rastgele seçilir ve özette yazılır: çalışma sonradan aynen tekrarlanabilir.
        long seed = config.seed() != null ? config.seed() : System.nanoTime();
        SimulatorStats stats = new SimulatorStats();
        Simulator simulator = new Simulator(
                config,
                seed,
                DeviceCatalog.of(config.devices()),
                ReadingGenerator.create(seed, config.anomalyRate()),   // değerler seed'den, eventId her zaman rastgele
                new DuplicatePolicy(config.duplicateRate(), new Random(seed + 1)),
                publisherFactory.apply(config.connection()),
                Pacer.real(config.rate()),
                stats,
                System::nanoTime);
        onCreated.accept(simulator);

        out.println("Simülatör başlıyor: " + config.describe(seed));
        RunSummary summary;
        try {
            summary = simulator.run();
        } catch (MqttConnectException e) {
            err.println(e.getMessage());
            return 1;
        }
        out.print(SummaryFormatter.format(summary));

        if (config.summaryFile() != null) {
            try {
                SummaryWriter.write(config.summaryFile(), summary);
                out.println("Özet dosyası yazıldı: " + config.summaryFile());
            } catch (IOException e) {
                err.println("Özet dosyası yazılamadı: " + e.getMessage());
                return 3;
            }
        }
        return summary.exitCode();
    }
}
