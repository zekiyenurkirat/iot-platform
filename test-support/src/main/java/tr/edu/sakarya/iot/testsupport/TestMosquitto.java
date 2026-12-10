package tr.edu.sakarya.iot.testsupport;

import java.nio.file.Path;
import java.util.Map;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * Tek kullanımlık Mosquitto: projenin gerçek {@code mosquitto.conf} ve {@code acl} dosyaları, aynı kullanıcılar
 * ({@code simulator}, {@code ingestion}, {@code saglik}), test sırasında üretilen sertifikalar. Yalnızca TLS 8883.
 */
public final class TestMosquitto {

    private static TestMosquitto instance;

    private final TestCertificates certificates = TestCertificates.generate();
    private final String simulatorPassword = Containers.randomPassword();
    private final String ingestionPassword = Containers.randomPassword();
    private final GenericContainer<?> container;

    private TestMosquitto() {
        Containers.requireRyukDisabled();
        Path root = Containers.projectRoot();
        // docker-compose'daki başlatma komutunun karşılığı; parola dosyası burada üretilir
        String start = "install -d -o mosquitto -g mosquitto -m 700 /mosquitto/run"
                + " && mosquitto_passwd -b -c /mosquitto/run/mosquitto-passwd simulator \"$SIM\""
                + " && mosquitto_passwd -b /mosquitto/run/mosquitto-passwd ingestion \"$ING\""
                + " && mosquitto_passwd -b /mosquitto/run/mosquitto-passwd saglik \"$ING\""
                + " && chown mosquitto:mosquitto /mosquitto/run/mosquitto-passwd"
                + " && install -o mosquitto -g mosquitto -m 600 /mosquitto/config/acl /mosquitto/run/"
                + " && exec /usr/sbin/mosquitto -c /mosquitto/config/mosquitto.conf";
        container = new GenericContainer<>("eclipse-mosquitto:2")
                .withEnv("SIM", simulatorPassword)
                .withEnv("ING", ingestionPassword)
                .withCopyFileToContainer(MountableFile.forHostPath(root.resolve("mosquitto/mosquitto.conf"), 0644),
                        "/mosquitto/config/mosquitto.conf")
                .withCopyFileToContainer(MountableFile.forHostPath(root.resolve("mosquitto/acl"), 0644),
                        "/mosquitto/config/acl")
                .withCopyFileToContainer(MountableFile.forHostPath(certificates.serverCertificate(), 0644),
                        "/mosquitto/certs/mosquitto.crt")
                .withCopyFileToContainer(MountableFile.forHostPath(certificates.serverKey(), 0644),
                        "/mosquitto/certs/mosquitto.key")
                .withCreateContainerCmdModifier(cmd -> {
                    cmd.withEntrypoint("/bin/sh", "-c");
                    Containers.publishOnLoopback(cmd, 8883);
                })
                .withCommand(new String[] {start})   // tek parça: withCommand(String) boşluklardan bölerdi
                .withTmpFs(Map.of("/mosquitto/data", "rw", "/mosquitto/log", "rw"))
                .withExposedPorts(8883)
                .waitingFor(Wait.forLogMessage(".*mosquitto version .* running.*\\n", 1));
        container.start();
    }

    public static synchronized TestMosquitto get() {
        if (instance == null) {
            instance = new TestMosquitto();
        }
        return instance;
    }

    public int port() {
        return container.getMappedPort(8883);
    }

    public Path caFile() {
        return certificates.ca();
    }

    public String simulatorPassword() {
        return simulatorPassword;
    }

    public String ingestionPassword() {
        return ingestionPassword;
    }
}
