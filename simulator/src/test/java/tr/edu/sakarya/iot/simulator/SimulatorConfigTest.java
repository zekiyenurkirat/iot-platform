package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tr.edu.sakarya.iot.simulator.SimulatorConfig.ParseResult;

class SimulatorConfigTest {

    private static ParseResult parse(Map<String, String> env, String... args) {
        return SimulatorConfig.parse(withPort(args), withCredentials(env));
    }

    private static ParseResult parse(String... args) {
        return parse(Map.of(), args);
    }

    /** Kimlik ve CA zorunlu; bunlarla ilgilenmeyen testler için eklenir (verilen değerler önceliklidir). */
    private static Map<String, String> withCredentials(Map<String, String> env) {
        Map<String, String> all = new java.util.HashMap<>(Map.of("MQTT_USERNAME", "simulator", "MQTT_PASSWORD",
                "yalnizca-test", "MQTT_CA_FILE", "src/test/resources/test-ca.pem"));
        all.putAll(env);
        return all;
    }

    /** --port zorunlu; port ile ilgilenmeyen testler için eklenir. */
    private static String[] withPort(String[] args) {
        return java.util.Arrays.stream(args).anyMatch(a -> a.startsWith("--port")) ? args
                : java.util.stream.Stream.concat(java.util.Arrays.stream(args), java.util.stream.Stream.of("--port=1883"))
                        .toArray(String[]::new);
    }

    private static boolean anyError(ParseResult result, String part) {
        return result.errors().stream().anyMatch(e -> e.contains(part));
    }

    // --- varsayılanlar ve tam parametre ---

    @Test
    void parametresizVarsayilanlarKullanilir() {
        SimulatorConfig c = parse().config();

        assertEquals("localhost", c.connection().host());
        assertEquals(1883, c.connection().port());
        assertEquals("simulator", c.connection().username());
        assertEquals(10, c.devices());
        assertEquals(10.0, c.rate());
        assertEquals(100, c.count());
        assertEquals(0.0, c.duplicateRate());
        assertEquals(0.0, c.anomalyRate());
        assertNull(c.seed());
        assertNull(c.summaryFile());
        assertEquals(Duration.ofSeconds(10), c.drainTimeout());
    }

    @Test
    void tumParametrelerOkunur() {
        ParseResult r = parse("--host=broker.local", "--port=8883", "--username=sim", "--devices=6", "--rate=250.5",
                "--count=5000", "--duplicate-rate=0.2", "--anomaly-rate=0.05", "--seed=-7",
                "--summary-file=out/ozet.json", "--drain-timeout=30");

        assertTrue(r.errors().isEmpty(), r.errors().toString());
        SimulatorConfig c = r.config();
        assertEquals("broker.local", c.connection().host());
        assertEquals(8883, c.connection().port());
        assertEquals("sim", c.connection().username());
        assertEquals(6, c.devices());
        assertEquals(250.5, c.rate());
        assertEquals(5000, c.count());
        assertEquals(0.2, c.duplicateRate());
        assertEquals(0.05, c.anomalyRate());
        assertEquals(-7L, c.seed());
        assertEquals(Path.of("out/ozet.json"), c.summaryFile());
        assertEquals(Duration.ofSeconds(30), c.drainTimeout());
    }

    @Test
    void yardimIstenirseAyarUretilmez() {
        ParseResult r = parse("--help");

        assertTrue(r.helpRequested());
        assertTrue(r.errors().isEmpty());
        assertNull(r.config());
        assertTrue(SimulatorConfig.usage().contains("--summary-file"));
    }

    // --- geçersiz değerler ---

    @ParameterizedTest
    @CsvSource({
            "--devices=0,--devices",
            "--devices=abc,--devices",
            "--rate=0,--rate",
            "--rate=-5,--rate",
            "--rate=abc,--rate",
            "--rate=NaN,--rate",
            "--count=0,--count",
            "--count=-1,--count",
            "--duplicate-rate=1.5,--duplicate-rate",
            "--duplicate-rate=-0.1,--duplicate-rate",
            "--anomaly-rate=2,--anomaly-rate",
            "--port=0,--port",
            "--port=70000,--port",
            "--seed=abc,--seed",
            "--drain-timeout=0,--drain-timeout",
            "--host=kotu host,--host",
            "--host=a/b,--host",
    })
    void gecersizDegerReddedilir(String arg, String expectedPart) {
        ParseResult r = parse(arg);

        assertNull(r.config());
        assertTrue(anyError(r, expectedPart), r.errors().toString());
    }

    @Test
    void bilinmeyenParametreVeBozukBicimReddedilir() {
        assertTrue(anyError(parse("--foo=1"), "Bilinmeyen parametre: --foo"));
        assertTrue(anyError(parse("devices=5"), "biçim --ad=değer"));
        assertTrue(anyError(parse("--devices"), "biçim --ad=değer"));
    }

    @Test
    void ayniParametreIkiKezVerilirseReddedilir() {
        assertTrue(anyError(parse("--rate=5", "--rate=6"), "birden fazla"));
    }

    @Test
    void tumHatalarBirlikteRaporlanir() {
        ParseResult r = parse("--devices=0", "--rate=abc", "--port=99999", "--foo=1");

        assertEquals(4, r.errors().size(), r.errors().toString());
    }

    // --- parola: komut satırından ASLA ---

    @ParameterizedTest
    @CsvSource({"--password=gizli123", "--pass=gizli123", "--db-passwd=gizli123", "--secret=gizli123"})
    void parolaKomutSatirindanVerilemezVeDegerHataMesajinaYazilmaz(String arg) {
        ParseResult r = parse(arg);

        assertNull(r.config());
        assertTrue(anyError(r, "MQTT_PASSWORD"));
        assertFalse(r.errors().toString().contains("gizli123"), "parola hata mesajına sızmamalı");
    }

    @Test
    void parolaAyriJetonOlarakVerilirseDegeriHataMesajinaYazilmaz() {
        // "--password gizli123" (iki ayrı jeton): ikinci jeton parola olabilir, hata mesajında görünmemeli
        ParseResult r = parse("--password", "gizli123");

        assertNull(r.config());
        assertFalse(r.errors().toString().contains("gizli123"), r.errors().toString());
    }

    @Test
    void parolaOrtamDegiskenindenOkunur() {
        ParseResult r = parse(Map.of("MQTT_USERNAME", "sim", "MQTT_PASSWORD", "gizli123"));

        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals("sim", r.config().connection().username());
        assertEquals("gizli123", r.config().connection().password());
    }

    @Test
    void usernameParametresiOrtamdakiKullaniciAdiniEzer() {
        ParseResult r = parse(Map.of("MQTT_USERNAME", "ortam", "MQTT_PASSWORD", "x"), "--username=parametre");

        assertEquals("parametre", r.config().connection().username());
    }

    /** Yardımcıların eklediği değerler olmadan: yalnızca verilenler. */
    private static ParseResult parseExactly(Map<String, String> env, String... args) {
        return SimulatorConfig.parse(args, env);
    }

    private static final String CA = "--cafile=src/test/resources/test-ca.pem";

    @Test
    void parolaVarKullaniciAdiYoksaReddedilir() {
        ParseResult r = parseExactly(Map.of("MQTT_PASSWORD", "gizli123"), "--port=8883", CA);

        assertNull(r.config());
        assertTrue(anyError(r, "Kullanıcı adı zorunlu"), r.errors().toString());
        assertFalse(r.errors().toString().contains("gizli123"));
    }

    @Test
    void bosParolaVeKullaniciAdiYokSayilirVeSimulatorBaslamaz() {
        ParseResult r = parseExactly(Map.of("MQTT_PASSWORD", "  ", "MQTT_USERNAME", ""), "--port=8883", CA);

        assertNull(r.config());
        assertTrue(anyError(r, "Kullanıcı adı zorunlu"), r.errors().toString());
        assertTrue(anyError(r, "MQTT_PASSWORD zorunlu"), r.errors().toString());
    }

    @Test
    void caDosyasiVerilmezseYaDaBozuksaSimulatorBaslamaz() {
        Map<String, String> kimlik = Map.of("MQTT_USERNAME", "simulator", "MQTT_PASSWORD", "x");

        assertTrue(anyError(parseExactly(kimlik, "--port=8883"), "CA sertifikası zorunlu"));
        assertTrue(anyError(parseExactly(kimlik, "--port=8883", "--cafile=yok/olmayan.crt"), "CA dosyası okunamadı"));
        assertTrue(anyError(parseExactly(kimlik, "--port=8883", "--cafile=pom.xml"), "CA dosyası"));
    }

    @Test
    void ayarNesnesiVeOzetSatiriParolaIcermez() {
        SimulatorConfig c = parse(Map.of("MQTT_USERNAME", "sim", "MQTT_PASSWORD", "gizli123"), "--seed=5").config();

        assertFalse(c.toString().contains("gizli123"), "toString parolayı göstermemeli");
        assertFalse(c.describe(5).contains("gizli123"), "başlangıç satırı parolayı göstermemeli");
        assertTrue(c.describe(5).contains("seed=5"));
    }

    @Test
    void port_verilmezse_hata_doner() {
        ParseResult r = SimulatorConfig.parse(new String[0], Map.of());

        assertTrue(r.errors().stream().anyMatch(e -> e.contains("--port verilmeli")), r.errors().toString());
    }
}
