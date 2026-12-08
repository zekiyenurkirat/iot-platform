package tr.edu.sakarya.iot.simulator;

import tr.edu.sakarya.iot.common.model.SensorType;

/**
 * Bir sensör tipinin birimi, normal değer aralığı ve anomali (alarm üretecek) aralığı.
 * Birimler ASCII tutuldu: terminalde yazı bozulması olmasın. U4'te alarm eşikleri bu aralıklarla uyumlu seçilecek.
 */
record SensorProfile(String unit, double normalMin, double normalMax, double anomalyMin, double anomalyMax) {

    static SensorProfile of(SensorType type) {
        return switch (type) {
            case TEMPERATURE -> new SensorProfile("C", 15, 35, 60, 80);
            case HUMIDITY -> new SensorProfile("%", 30, 70, 90, 100);
            case VIBRATION -> new SensorProfile("mm/s", 0, 5, 20, 30);
        };
    }
}
