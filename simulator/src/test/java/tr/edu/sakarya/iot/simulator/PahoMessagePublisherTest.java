package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;

/** Gerçek broker gerektirmeyen Paho testleri: bağlantı seçenekleri ve bağlantısız davranış. Broker testi U10'da. */
class PahoMessagePublisherTest {

    @Test
    void baglantiSecenekleriMqtt311CleanSessionVeYenidenBaglanmaKapali() {
        MqttConnectOptions o = PahoMessagePublisher.connectOptions(new MqttConnectionSettings("localhost", 1883, null, null, java.nio.file.Path.of("src/test/resources/test-ca.pem")));

        assertEquals(MqttConnectOptions.MQTT_VERSION_3_1_1, o.getMqttVersion(), "3.1'e geri düşmemeli");
        assertTrue(o.isCleanSession());
        assertFalse(o.isAutomaticReconnect(), "sessiz yeniden bağlanma olmamalı");
        assertNull(o.getUserName());
    }

    @Test
    void paholuSinirSemafordanBuyukTutulur() {
        MqttConnectOptions o = PahoMessagePublisher.connectOptions(new MqttConnectionSettings("localhost", 1883, null, null, java.nio.file.Path.of("src/test/resources/test-ca.pem")));

        assertTrue(o.getMaxInflight() > PahoMessagePublisher.MAX_IN_FLIGHT,
                "Paho sınırı semafordan büyük olmalı ki Paho sınırına hiç çarpmayalım");
    }

    @Test
    void kullaniciAdiVeParolaBaglantiSeceneklerineGecer() {
        MqttConnectOptions o = PahoMessagePublisher.connectOptions(new MqttConnectionSettings("localhost", 1883, "sim", "gizli", java.nio.file.Path.of("src/test/resources/test-ca.pem")));

        assertEquals("sim", o.getUserName());
        assertEquals("gizli", new String(o.getPassword()));
    }

    @Test
    void baglantisizYayinHataIleBiterVeSemaforSizdirmaz() {
        PahoMessagePublisher publisher = new PahoMessagePublisher(new MqttConnectionSettings("localhost", 1883, null, null, java.nio.file.Path.of("src/test/resources/test-ca.pem")));

        assertFalse(publisher.isConnected());
        // Semafor sızsaydı 1000. çağrıdan sonra her çağrı 5 sn bekler, bu test zaman aşımına uğrardı.
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (int i = 0; i < 1500; i++) {
                CompletableFuture<Void> f = publisher.publish("sensors/sensor-001/TEMPERATURE", "{}");
                assertTrue(f.isCompletedExceptionally());
            }
        });
    }

    @Test
    void baglantisizKapatmaHataVermez() {
        new PahoMessagePublisher(new MqttConnectionSettings("localhost", 1883, null, null, java.nio.file.Path.of("src/test/resources/test-ca.pem"))).close();
    }
}
