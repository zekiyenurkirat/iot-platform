package tr.edu.sakarya.iot.testsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Her test çalıştırmasında yeni bir CA ve sunucu sertifikası (JDK'nın keytool'u ile). Anahtarlar geçici klasördedir,
 * depoya girmez; projenin {@code certs/} klasörüne dokunulmaz.
 */
public record TestCertificates(Path ca, Path serverCertificate, Path serverKey) {

    static TestCertificates generate() {
        try {
            Path dir = Files.createTempDirectory("iot-test-sertifika");
            String password = Containers.randomPassword();
            Path caStore = dir.resolve("ca.p12");
            Path serverStore = dir.resolve("server.p12");
            Path ca = dir.resolve("ca.crt");
            Path request = dir.resolve("server.csr");
            Path certificate = dir.resolve("server.crt");
            Path key = dir.resolve("server.key");

            keytool(password, caStore, "-genkeypair", "-alias", "ca", "-keyalg", "EC", "-groupname", "secp256r1",
                    "-dname", "CN=Test CA", "-validity", "2", "-ext", "bc:critical=ca:true");
            keytool(password, caStore, "-exportcert", "-alias", "ca", "-rfc", "-file", ca.toString());
            keytool(password, serverStore, "-genkeypair", "-alias", "server", "-keyalg", "EC", "-groupname",
                    "secp256r1", "-dname", "CN=localhost", "-validity", "2");
            keytool(password, serverStore, "-certreq", "-alias", "server", "-file", request.toString());
            keytool(password, caStore, "-gencert", "-alias", "ca", "-infile", request.toString(), "-outfile",
                    certificate.toString(), "-rfc", "-validity", "2", "-ext", "SAN=dns:localhost,ip:127.0.0.1",
                    "-ext", "eku=serverAuth");

            KeyStore store = KeyStore.getInstance("PKCS12");
            try (var in = Files.newInputStream(serverStore)) {
                store.load(in, password.toCharArray());
            }
            Key privateKey = store.getKey("server", password.toCharArray());
            Files.writeString(key, "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                            .encodeToString(privateKey.getEncoded())
                    + "\n-----END PRIVATE KEY-----\n", StandardCharsets.US_ASCII);
            return new TestCertificates(ca, certificate, key);
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("test sertifikaları üretilemedi", e);
        }
    }

    private static void keytool(String password, Path store, String... arguments) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
        command.addAll(List.of(arguments));
        command.addAll(List.of("-keystore", store.toString(), "-storetype", "PKCS12", "-storepass", password));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        try {
            if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IllegalStateException("keytool başarısız: " + output);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
