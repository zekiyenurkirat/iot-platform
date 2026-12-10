package tr.edu.sakarya.iot.simulator;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;
import tr.edu.sakarya.iot.common.mqtt.MqttTls;

/**
 * Simülatörün komut satırı ayarları ve okuyucusu.
 *
 * <p>Biçim yalnızca {@code --ad=değer}. Tüm hatalar birlikte raporlanır. Parola parametresi yoktur:
 * parola {@code MQTT_PASSWORD} ortam değişkeninden okunur ({@link MqttConnectionSettings}).
 *
 * @param seed yalnızca DEĞERLERİ ve mükerrer kararını belirler; eventId her zaman UUID.randomUUID() ile üretilir
 *             (null ise rastgele seçilir ve özette yazılır)
 */
public record SimulatorConfig(
        MqttConnectionSettings connection,
        int devices,
        double rate,
        long count,
        double duplicateRate,
        double anomalyRate,
        Long seed,
        Path summaryFile,
        Duration drainTimeout) {

    public static final int DEFAULT_DEVICES = 10;
    public static final double DEFAULT_RATE = 10;
    public static final long DEFAULT_COUNT = 100;
    public static final int DEFAULT_DRAIN_SECONDS = 10;

    private static final Set<String> ALLOWED = Set.of("host", "port", "username", "devices", "rate", "count",
            "duplicate-rate", "anomaly-rate", "seed", "summary-file", "drain-timeout", "cafile");
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9._-]+");

    /** Okuma sonucu: ya ayarlar, ya hata listesi, ya da yalnızca yardım istendi. */
    public record ParseResult(SimulatorConfig config, List<String> errors, boolean helpRequested) {
    }

    public static ParseResult parse(String[] args, Map<String, String> env) {
        Map<String, String> values = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        boolean help = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--help") || arg.equals("-h")) {
                help = true;
                continue;
            }
            int eq = arg.indexOf('=');
            if (!arg.startsWith("--") || eq < 3) {
                // Değeri ekrana yazmayız: "--password gizli" gibi yanlış kullanımda parola hata mesajına sızmasın.
                errors.add("Geçersiz parametre (sıra " + (i + 1) + "): biçim --ad=değer olmalı");
                continue;
            }
            String key = arg.substring(2, eq);
            String lower = key.toLowerCase(Locale.ROOT);
            if (lower.contains("pass") || lower.contains("pwd") || lower.contains("secret")) {
                errors.add("Parola komut satırından verilmez; " + MqttConnectionSettings.PASSWORD_ENV
                        + " ortam değişkenini kullanın");
                continue;
            }
            if (!ALLOWED.contains(key)) {
                errors.add("Bilinmeyen parametre: --" + key);
                continue;
            }
            if (values.putIfAbsent(key, arg.substring(eq + 1)) != null) {
                errors.add("--" + key + " birden fazla kez verilmiş");
            }
        }
        if (help) {
            return new ParseResult(null, List.of(), true);
        }

        String host = values.getOrDefault("host", "localhost");
        if (!HOST.matcher(host).matches()) {
            errors.add("--host geçerli bir sunucu adı olmalı");
        }
        // Varsayılan port yoktur: yanlış brokera bağlanmamak için port açıkça verilir (problem notları P10)
        if (!values.containsKey("port")) {
            errors.add("--port verilmeli (scripts/run-simulator.ps1 .env'deki MQTT_HOST_PORT'u verir)");
        }
        int port = intValue(values, "port", 1, 1, 65_535, errors);
        int devices = intValue(values, "devices", DEFAULT_DEVICES, 1, 100_000, errors);
        double rate = doubleValue(values, "rate", DEFAULT_RATE, errors);
        if (values.containsKey("rate") && (rate <= 0 || rate > 1_000_000)) {
            errors.add("--rate 0'dan büyük ve en fazla 1000000 olmalı");
        }
        long count = longValue(values, "count", DEFAULT_COUNT, 1, 1_000_000_000L, errors);
        double duplicateRate = unitInterval(values, "duplicate-rate", errors);
        double anomalyRate = unitInterval(values, "anomaly-rate", errors);
        int drainSeconds = intValue(values, "drain-timeout", DEFAULT_DRAIN_SECONDS, 1, 3_600, errors);

        Long seed = null;
        if (values.containsKey("seed")) {
            try {
                seed = Long.parseLong(values.get("seed"));
            } catch (NumberFormatException e) {
                errors.add("--seed bir tam sayı olmalı");
            }
        }

        Path summaryFile = null;
        if (values.containsKey("summary-file")) {
            try {
                summaryFile = Path.of(values.get("summary-file"));
            } catch (InvalidPathException e) {
                errors.add("--summary-file geçerli bir dosya yolu olmalı");
            }
        }

        // Broker anonim bağlantıyı reddeder; eksik kimlik ya da CA ile hiç başlanmaz
        String username = blankToNull(values.getOrDefault("username", env.get(MqttConnectionSettings.USERNAME_ENV)));
        String password = blankToNull(env.get(MqttConnectionSettings.PASSWORD_ENV));
        if (username == null) {
            errors.add("Kullanıcı adı zorunlu (--username veya " + MqttConnectionSettings.USERNAME_ENV + ")");
        }
        if (password == null) {
            errors.add(MqttConnectionSettings.PASSWORD_ENV + " zorunlu (ortam değişkeni olarak verilmeli)");
        }
        Path caFile = null;
        String ca = blankToNull(values.getOrDefault("cafile", env.get(MqttConnectionSettings.CA_FILE_ENV)));
        if (ca == null) {
            errors.add("CA sertifikası zorunlu (--cafile veya " + MqttConnectionSettings.CA_FILE_ENV + ")");
        } else {
            try {
                caFile = Path.of(ca);
                MqttTls.socketFactory(caFile);   // yanlış dosya bağlantı anında değil, başlarken söylensin
            } catch (IllegalArgumentException e) {   // InvalidPathException da buraya düşer
                errors.add(e.getMessage());
            }
        }

        if (!errors.isEmpty()) {
            return new ParseResult(null, List.copyOf(errors), false);
        }
        SimulatorConfig config = new SimulatorConfig(new MqttConnectionSettings(host, port, username, password, caFile),
                devices, rate, count, duplicateRate, anomalyRate, seed, summaryFile, Duration.ofSeconds(drainSeconds));
        return new ParseResult(config, List.of(), false);
    }

    /** Başlangıçta ekrana yazılan tek satırlık ayar özeti; parola içermez. */
    public String describe(long effectiveSeed) {
        return String.format(Locale.ROOT,
                "broker=%s, cihaz=%d, hız=%.1f msg/sn, benzersiz mesaj=%d, mükerrer oranı=%.2f, anomali oranı=%.2f, seed=%d%s",
                connection.serverUri(), devices, rate, count, duplicateRate, anomalyRate, effectiveSeed,
                summaryFile == null ? "" : ", özet dosyası=" + summaryFile);
    }

    public static String usage() {
        return """
                Sanal sensör simülatörü: Mosquitto'ya MQTT 3.1.1 (QoS 1) ile mesaj gönderir.

                Kullanım: java -jar simulator-0.1.0-SNAPSHOT.jar [--ad=değer ...]

                  --host=localhost        MQTT sunucusu
                  --port=N                MQTT portu (zorunlu; varsayılanı yok)
                  --username=ad           Kullanıcı adı (ya da MQTT_USERNAME ortam değişkeni; zorunlu)
                  --cafile=yol            Brokerı doğrulayacak CA sertifikası (ya da MQTT_CA_FILE; zorunlu)
                  --devices=10            Sanal sensör sayısı (tipler sırayla: sıcaklık, nem, titreşim)
                  --rate=10               Saniyedeki TOPLAM mesaj sayısı (mükerrerler dahil)
                  --count=100             Üretilecek BENZERSİZ mesaj sayısı
                  --duplicate-rate=0.0    0-1: bir mesajın hemen ardından aynısının tekrar gönderilme olasılığı
                  --anomaly-rate=0.0      0-1: değerin normal aralığın dışına çıkma olasılığı
                  --seed=N                Aynı seed aynı değerleri üretir (eventId HER ZAMAN rastgeledir)
                  --summary-file=yol      Özeti JSON dosyasına da yazar
                  --drain-timeout=10      Bitişte onay (PUBACK) beklenecek en fazla saniye
                  --help                  Bu yardım

                Parola: komut satırından verilmez, MQTT_PASSWORD ortam değişkeninden okunur.
                Çıkış kodu: 0 tamam, 1 hata/onaysız mesaj/bağlantı sorunu, 2 hatalı parametre,
                            3 özet dosyası yazılamadı, 130 Ctrl+C ile kesildi (hata ve onaysız mesaj yoksa).
                Windows notu: PATH'teki Oracle "javapath\\java.exe" bir yönlendiricidir; gerçek JVM'i alt süreç
                olarak başlatır. Ctrl+C'de kabuk yönlendiriciyi bekler ve 130 yerine 0xC000013A (-1073741510)
                görür, istem de özet yazılmadan döner. Gerçek java.exe'yi kullanan betik: scripts\\run-simulator.ps1
                (JAVA_HOME gerekir).

                Türkçe karakterler terminalde bozuk görünürse: java -Dstdout.encoding=UTF-8 -jar ...
                """;
    }

    // ---- küçük yardımcılar ----

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static int intValue(Map<String, String> values, String key, int def, int min, int max, List<String> errors) {
        String raw = values.get(key);
        if (raw == null) {
            return def;
        }
        try {
            int v = Integer.parseInt(raw);
            if (v < min || v > max) {
                errors.add("--" + key + " " + min + " ile " + max + " arasında olmalı");
            }
            return v;
        } catch (NumberFormatException e) {
            errors.add("--" + key + " bir tam sayı olmalı");
            return def;
        }
    }

    private static long longValue(Map<String, String> values, String key, long def, long min, long max, List<String> errors) {
        String raw = values.get(key);
        if (raw == null) {
            return def;
        }
        try {
            long v = Long.parseLong(raw);
            if (v < min || v > max) {
                errors.add("--" + key + " " + min + " ile " + max + " arasında olmalı");
            }
            return v;
        } catch (NumberFormatException e) {
            errors.add("--" + key + " bir tam sayı olmalı");
            return def;
        }
    }

    private static double doubleValue(Map<String, String> values, String key, double def, List<String> errors) {
        String raw = values.get(key);
        if (raw == null) {
            return def;
        }
        try {
            double v = Double.parseDouble(raw);
            if (!Double.isFinite(v)) {
                errors.add("--" + key + " sonlu bir sayı olmalı");
            }
            return v;
        } catch (NumberFormatException e) {
            errors.add("--" + key + " bir sayı olmalı");
            return def;
        }
    }

    private static double unitInterval(Map<String, String> values, String key, List<String> errors) {
        double v = doubleValue(values, key, 0.0, errors);
        if (values.containsKey(key) && (v < 0 || v > 1)) {
            errors.add("--" + key + " 0 ile 1 arasında olmalı");
        }
        return v;
    }
}
