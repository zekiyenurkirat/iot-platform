package tr.edu.sakarya.iot.common.mqtt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MqttConnectionSettingsTest {

    @Test
    void sunucuAdresiHostVePorttanUretilir() {
        assertEquals("ssl://localhost:1883", new MqttConnectionSettings("localhost", 1883, null, null, null).serverUri());
        assertEquals("ssl://broker.local:1884", new MqttConnectionSettings("broker.local", 1884, "u", "p", null).serverUri());
    }

    @Test
    void toStringParolayiGizler() {
        MqttConnectionSettings s = new MqttConnectionSettings("localhost", 1883, "sim", "cokgizliparola", null);

        assertFalse(s.toString().contains("cokgizliparola"));
        assertTrue(s.toString().contains("****"));
        assertTrue(s.toString().contains("sim"));
    }

    @Test
    void parolasizAyarDaGuvenleYazdirilir() {
        assertTrue(new MqttConnectionSettings("localhost", 1883, null, null, null).toString().contains("password=yok"));
    }

    @Test
    void parolaVarKullaniciAdiYoksaOlusturulamaz() {
        assertThrows(IllegalArgumentException.class, () -> new MqttConnectionSettings("localhost", 1883, null, "p", null));
    }

    @Test
    void kimlikBilgisiVarlikKontrolu() {
        assertFalse(new MqttConnectionSettings("h", 1, null, null, null).hasCredentials());
        assertTrue(new MqttConnectionSettings("h", 1, "u", null, null).hasCredentials());
    }
}
