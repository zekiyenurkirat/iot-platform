package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.mqtt.MqttConnectionSettings;

/** Paho bağlantı seçenekleri: kalıcı oturum, MQTT 3.1.1, yeniden bağlanmayı biz yönetiriz. */
class MqttReceiverTest {

    @Test
    void kalici_oturum_ve_mqtt_3_1_1_ve_otomatik_yeniden_baglanma_kapali() {
        MqttConnectOptions o = MqttReceiver.connectOptions(new MqttConnectionSettings("localhost", 1883, null, null, java.nio.file.Path.of("src/test/resources/test-ca.pem")));

        assertFalse(o.isCleanSession(), "cleanSession=false: servis kapalıyken gelen mesajlar broker'da beklesin");
        assertEquals(MqttConnectOptions.MQTT_VERSION_3_1_1, o.getMqttVersion());
        assertFalse(o.isAutomaticReconnect(), "yeniden bağlanmayı OrderedAcker nesli için kendimiz yönetiriz");
        assertNull(o.getUserName());
    }

    @Test
    void kimlik_bilgileri_verilirse_secenege_yazilir() {
        MqttConnectOptions o = MqttReceiver.connectOptions(new MqttConnectionSettings("h", 1883, "alim", "parola123456", java.nio.file.Path.of("src/test/resources/test-ca.pem")));

        assertEquals("alim", o.getUserName());
        assertArrayEquals("parola123456".toCharArray(), o.getPassword());
    }
}
