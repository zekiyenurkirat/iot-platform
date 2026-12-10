package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Gerçek sunucu HTTPS ile açılır: sertifikaya güvenen istemci bağlanır, güvenmeyen reddeder, şifresiz HTTP yanıt
 * alamaz. Anahtar deposu test çalışırken keytool ile üretilir (depoda anahtar yoktur).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "DB_PORT=1",
        "spring.datasource.password=yalnizca-test",
        "app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"})
class HttpsOnlyTest {

    private static final String PASSWORD = "yalnizca-test-depo";
    private static final Path KEYSTORE = createKeystore();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void keystore(DynamicPropertyRegistry registry) {
        registry.add("API_KEYSTORE", () -> KEYSTORE.toString().replace('\\', '/'));
        registry.add("API_KEYSTORE_PASSWORD", () -> PASSWORD);
    }

    private static Path createKeystore() {
        try {
            Path file = Files.createTempDirectory("api-tls").resolve("test.p12");
            Process keytool = new ProcessBuilder(List.of(
                    Path.of(System.getProperty("java.home"), "bin", "keytool").toString(), "-genkeypair",
                    "-alias", "query-api", "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=localhost",
                    "-ext", "SAN=dns:localhost,ip:127.0.0.1", "-validity", "2", "-storetype", "PKCS12",
                    "-keystore", file.toString(), "-storepass", PASSWORD)).inheritIO().start();
            if (!keytool.waitFor(60, TimeUnit.SECONDS) || keytool.exitValue() != 0) {
                throw new IllegalStateException("keytool başarısız");
            }
            return file;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private HttpsURLConnection https() throws IOException {
        return (HttpsURLConnection) URI.create("https://127.0.0.1:" + port + "/v3/api-docs").toURL().openConnection();
    }

    @Test
    void sertifikaya_guvenen_istemci_https_ile_baglanir() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE.toFile(), PASSWORD.toCharArray());
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("api", store.getCertificate("query-api"));
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trust.getTrustManagers(), null);

        HttpsURLConnection connection = https();
        connection.setSSLSocketFactory(context.getSocketFactory());

        assertEquals(200, connection.getResponseCode());
    }

    @Test
    void sertifikayi_tanimayan_istemci_baglanmaz() {
        assertThrows(SSLHandshakeException.class, () -> https().getResponseCode());
    }

    @Test
    void sifresiz_http_istegi_yanit_alamaz() throws IOException {
        HttpURLConnection plain = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/v3/api-docs").toURL()
                .openConnection();

        int status;
        try {
            status = plain.getResponseCode();
        } catch (IOException closed) {
            return;   // bağlantı kapatıldı: yanıt yok
        }
        assertNotEquals(200, status);
        assertEquals(400, status, "Tomcat şifresiz isteği 400 ile reddeder");
    }
}
