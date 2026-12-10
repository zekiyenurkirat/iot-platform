package tr.edu.sakarya.iot.testsupport;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Tek kullanımlık Kafka (compose ile aynı imaj, tek broker, KRaft). Test JVM'i başına bir kez başlar. Testler her
 * seferinde yeni konu açar; veri bellektedir, disk açılmaz.
 */
public final class TestKafka {

    private static TestKafka instance;

    private final KafkaContainer container;

    private TestKafka() {
        Containers.requireRyukDisabled();
        container = new KafkaContainer("apache/kafka:3.9.1")
                .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false")
                .withEnv("KAFKA_HEAP_OPTS", "-Xms256m -Xmx512m")
                .withTmpFs(Map.of("/var/lib/kafka/data", "rw", "/etc/kafka/secrets", "rw", "/mnt/shared/config", "rw"))
                .withCreateContainerCmdModifier(cmd -> Containers.publishOnLoopback(cmd, 9092));
        container.start();
    }

    public static synchronized TestKafka get() {
        if (instance == null) {
            instance = new TestKafka();
        }
        return instance;
    }

    public String bootstrapServers() {
        return container.getBootstrapServers();
    }

    public void createTopic(String name, int partitions) {
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(name, partitions, (short) 1))).all().get(30, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("konu açılamadı: " + name, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
