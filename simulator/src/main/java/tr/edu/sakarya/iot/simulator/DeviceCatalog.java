package tr.edu.sakarya.iot.simulator;

import java.util.ArrayList;
import java.util.List;
import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * N sanal sensör (cihaz). Her cihazın tek bir sensör tipi vardır (2. rapor, ER diyagramı: devices tablosu).
 * Tipler sırayla dağıtılır: sensor-001 sıcaklık, sensor-002 nem, sensor-003 titreşim, sensor-004 sıcaklık...
 */
public final class DeviceCatalog {

    /** Sanal bir sensör: kimliği ve tipi. */
    public record Device(String deviceId, SensorType sensorType) {
    }

    private final List<Device> devices;

    private DeviceCatalog(List<Device> devices) {
        this.devices = List.copyOf(devices);
    }

    public static DeviceCatalog of(int count) {
        if (count < 1) {
            throw new IllegalArgumentException("En az bir cihaz gerekir");
        }
        SensorType[] types = SensorType.values();
        List<Device> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new Device(String.format("sensor-%03d", i + 1), types[i % types.length]));
        }
        return new DeviceCatalog(list);
    }

    public int size() {
        return devices.size();
    }

    /** Sıradaki mesajın cihazı: cihazlar sırayla (döngüsel) kullanılır. */
    public Device at(long messageIndex) {
        return devices.get((int) (messageIndex % devices.size()));
    }
}
