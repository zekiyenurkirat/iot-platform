package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;
import tr.edu.sakarya.iot.testsupport.TestMosquitto;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Y8: simülatörün gerçek yayıncısı gerçek Mosquitto'ya TLS ile yayımlar; abone tarafı özetle karşılaştırır. */
@Tag("entegrasyon")
class GercekBrokerSimulatorTest {

    @Test
    void gercek_brokera_yayimlanan_mesajlar_ozetle_ayni(@TempDir Path dir) throws Exception {
        TestMosquitto broker = TestMosquitto.get();
        List<String> received = new CopyOnWriteArrayList<>();
        MqttConnectionSettings ingestion = new MqttConnectionSettings("127.0.0.1", broker.port(), "ingestion",
                broker.ingestionPassword(), broker.caFile());
        MqttClient subscriber = new MqttClient(ingestion.serverUri(), "y8-abone", new MemoryPersistence());
        subscriber.connect(PahoMessagePublisher.connectOptions(ingestion));
        subscriber.subscribe("sensors/#", 1,
                (topic, message) -> received.add(new String(message.getPayload(), StandardCharsets.UTF_8)));

        Path summaryFile = dir.resolve("ozet.json");
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int code = SimulatorMain.run(new String[] {"--host=127.0.0.1", "--port=" + broker.port(), "--username=simulator",
                        "--cafile=" + broker.caFile(), "--devices=3", "--count=100", "--rate=500",
                        "--duplicate-rate=0.3", "--summary-file=" + summaryFile},
                Map.of("MQTT_PASSWORD", broker.simulatorPassword()),
                new PrintStream(new ByteArrayOutputStream()), new PrintStream(errors),
                PahoMessagePublisher::new, simulator -> {
                });
        assertEquals(0, code, errors.toString());
        JsonNode summary = JsonMapper.builder().build().readTree(Files.readString(summaryFile));

        long total = summary.get("totalSent").longValue();
        long deadline = System.nanoTime() + 30_000_000_000L;
        while (received.size() < total && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        subscriber.disconnect();
        subscriber.close();

        JsonMapper mapper = JsonMapper.builder().build();
        long unique = received.stream().map(body -> mapper.readTree(body).get("eventId").stringValue())
                .collect(Collectors.toSet()).size();
        assertEquals(total, received.size(), "gönderilen her mesaj abonede");
        assertEquals(100, unique, "benzersiz eventId");
        assertEquals(summary.get("uniqueSent").longValue(), unique);
        assertTrue(summary.get("duplicateSent").longValue() > 0, "mükerrer de gönderildi");
        System.out.println("Y8 | simulator -> gercek broker (TLS): gonderilen=" + total + " alinan=" + received.size()
                + " benzersiz=" + unique);
    }
}
