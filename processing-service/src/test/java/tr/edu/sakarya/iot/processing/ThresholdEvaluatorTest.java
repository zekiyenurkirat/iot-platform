package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorType;

class ThresholdEvaluatorTest {

    private static final Threshold TEMP = new Threshold(10, 50);

    @Test
    void aralik_icindeki_deger_alarm_uretmez() {
        assertTrue(ThresholdEvaluator.evaluate(SensorType.TEMPERATURE, 25.0, TEMP).isEmpty());
    }

    @Test
    void sinir_degerlerinin_kendisi_alarm_uretmez() {
        assertTrue(ThresholdEvaluator.evaluate(SensorType.TEMPERATURE, 10.0, TEMP).isEmpty(), "değer = alt eşik");
        assertTrue(ThresholdEvaluator.evaluate(SensorType.TEMPERATURE, 50.0, TEMP).isEmpty(), "değer = üst eşik");
    }

    @Test
    void ust_esigin_hemen_ustu_alarm_uretir() {
        Optional<String> alarm = ThresholdEvaluator.evaluate(SensorType.TEMPERATURE, 50.1, TEMP);

        assertEquals("deger 50.1 ust esik 50.0 uzerinde (TEMPERATURE)", alarm.orElseThrow());
    }

    @Test
    void alt_esigin_hemen_alti_alarm_uretir() {
        Optional<String> alarm = ThresholdEvaluator.evaluate(SensorType.TEMPERATURE, 9.9, TEMP);

        assertEquals("deger 9.9 alt esik 10.0 altinda (TEMPERATURE)", alarm.orElseThrow());
    }

    @Test
    void alarm_iletisi_yalnizca_ascii_icerir_ve_sutuna_sigar() {
        String message = ThresholdEvaluator.evaluate(SensorType.VIBRATION, 123456.789, new Threshold(0, 10)).orElseThrow();

        assertTrue(message.chars().allMatch(c -> c < 128), "ASCII olmalı: " + message);
        assertTrue(message.length() <= 255, "alarms.message varchar(255)");
    }
}
