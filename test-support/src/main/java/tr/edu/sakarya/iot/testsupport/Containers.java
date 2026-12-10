package tr.edu.sakarya.iot.testsupport;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Test kapsayıcılarının ortak kuralları. */
public final class Containers {

    private Containers() {
    }

    /**
     * Portu yalnızca 127.0.0.1'de, rastgele bir host portuna yayımlar. Testcontainers'ın varsayılanı bütün ağ
     * arayüzleridir; test veritabanı ve kimliksiz Kafka ağdan erişilebilir olmasın.
     */
    static void publishOnLoopback(CreateContainerCmd cmd, int containerPort) {
        cmd.getHostConfig().withPortBindings(
                new PortBinding(Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(containerPort)));
    }

    /**
     * Kapsayıcı açmadan önce çağrılır. Ryuk açık olsaydı portu bütün ağ arayüzlerinde, kimlik sormadan dinlerdi
     * (ADR-0012). Maven ayarı kök POM'dadır; testi IDE'den çalıştırırken aynı değişken elle verilmelidir.
     */
    static void requireRyukDisabled() {
        if (!"true".equalsIgnoreCase(System.getenv("TESTCONTAINERS_RYUK_DISABLED"))) {
            throw new IllegalStateException("Testcontainers Ryuk açık olurdu: TESTCONTAINERS_RYUK_DISABLED=true verin "
                    + "(mvnw ile çalıştırınca kök POM verir; IDE'de çalıştırma yapılandırmasına ekleyin). ADR-0012");
        }
    }

    /** Her çalıştırmada yeni parola: depoda ya da ayar dosyasında test parolası tutulmaz. */
    public static String randomPassword() {
        return "T" + UUID.randomUUID().toString().replace("-", "");
    }

    /** Proje kökü: docker-compose.yml'in bulunduğu ilk üst klasör (testler modül klasöründe çalışır). */
    public static Path projectRoot() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.exists(dir.resolve("docker-compose.yml"))) {
                return dir;
            }
        }
        throw new IllegalStateException("proje kökü bulunamadı (docker-compose.yml)");
    }
}
