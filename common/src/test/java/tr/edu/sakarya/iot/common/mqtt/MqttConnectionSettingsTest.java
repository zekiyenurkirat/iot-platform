package tr.edu.sakarya.iot.common.mqtt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MqttConnectionSettingsTest {

    @Test
    void sunucuAdresiHostVePorttanUretilir() {
        assertEquals("tcp://localhost:1883", new MqttConnectionSettings("localhost", 1883, null, null).serverUri());
        assertEquals("tcp://broker.local:1884", new MqttConnectionSettings("broker.local", 1884, "u", "p").serverUri());
    }

    @Test
    void toStringParolayiGizler() {
        MqttConnectionSettings s = new MqttConnectionSettings("localhost", 1883, "sim", "cokgizliparola");

        assertFalse(s.toString().contains("cokgizliparola"));
        assertTrue(s.toString().contains("****"));
        assertTrue(s.toString().contains("sim"));
    }

    @Test
    void parolasizAyarDaGuvenleYazdirilir() {
        assertTrue(new MqttConnectionSettings("localhost", 1883, null, null).toString().contains("password=yok"));
    }

    @Test
    void parolaVarKullaniciAdiYoksaOlusturulamaz() {
        assertThrows(IllegalArgumentException.class, () -> new MqttConnectionSettings("localhost", 1883, null, "p"));
    }

    @Test
    void kimlikBilgisiVarlikKontrolu() {
        assertFalse(new MqttConnectionSettings("h", 1, null, null).hasCredentials());
        assertTrue(new MqttConnectionSettings("h", 1, "u", null).hasCredentials());
    }
}
