package tr.edu.sakarya.iot.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorType;

class DeviceCatalogTest {

    @Test
    void cihazKimlikleriSiraliVeUcHaneliDir() {
        DeviceCatalog catalog = DeviceCatalog.of(7);

        assertEquals(7, catalog.size());
        assertEquals("sensor-001", catalog.at(0).deviceId());
        assertEquals("sensor-007", catalog.at(6).deviceId());
    }

    @Test
    void sensorTipleriSirayla_sicaklik_nem_titresim_seklinde_dagitilir() {
        DeviceCatalog catalog = DeviceCatalog.of(7);

        List<SensorType> types = List.of(0, 1, 2, 3, 4, 5, 6).stream().map(i -> catalog.at(i).sensorType()).toList();

        assertEquals(List.of(SensorType.TEMPERATURE, SensorType.HUMIDITY, SensorType.VIBRATION,
                SensorType.TEMPERATURE, SensorType.HUMIDITY, SensorType.VIBRATION, SensorType.TEMPERATURE), types);
    }

    @Test
    void mesajIndeksiCihazlarinUzerindeDongusel_doner() {
        DeviceCatalog catalog = DeviceCatalog.of(3);

        assertEquals("sensor-001", catalog.at(3).deviceId());
        assertEquals("sensor-002", catalog.at(4).deviceId());
        assertEquals(catalog.at(0), catalog.at(300));
    }

    @Test
    void enAzBirCihazGerekir() {
        assertThrows(IllegalArgumentException.class, () -> DeviceCatalog.of(0));
    }

    @Test
    void cihazKimligiBinuAsarsaGenisler() {
        assertEquals("sensor-1000", DeviceCatalog.of(1000).at(999).deviceId());
    }
}
