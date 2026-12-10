package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Properties;
import org.junit.jupiter.api.Test;

class ProcessingMainTest {

    @Test
    void offset_otomatik_kaydi_kapali_ve_baslangic_ayari_yapilandirmadan_gelir() {
        ProcessingConfig c = ProcessingConfig.fromEnv(java.util.Map.of("DB_PASSWORD", "x", "DB_PORT", "5499")).config();

        Properties p = ProcessingMain.consumerProperties(c);

        assertEquals("false", p.get("enable.auto.commit"), "offset'i yalnızca ProcessingLoop kaydeder");
        assertEquals("earliest", p.get("auto.offset.reset"));
        assertEquals("iot-processing", p.get("group.id"));
        assertEquals("500", p.get("max.poll.records"));
    }

    @Test
    void ozet_dengeyi_ve_sonucu_yazar() {
        ProcessingStats stats = new ProcessingStats();
        stats.add(new ProcessingStats.Counts(10, 5, 3, 2, 1, 1));

        String clean = ProcessingMain.summary(stats, true);
        String failed = ProcessingMain.summary(stats, false);

        assertTrue(clean.contains("TEMİZ KAPANIŞ"));
        assertTrue(clean.contains("0 olmalı): 0"), "denge sıfır: " + clean);
        assertTrue(clean.contains("zaten kayıtlıydı"), clean);
        assertTrue(failed.contains("HATAYLA DURDU"));
        assertFalse(failed.contains("TEMİZ"));
    }

    @Test
    void sayac_satiri_butun_sayaclari_icerir() {
        ProcessingStats stats = new ProcessingStats();
        stats.add(new ProcessingStats.Counts(5, 2, 1, 1, 1, 1));

        String line = stats.line();

        assertTrue(line.contains("alınan=5"));
        assertTrue(line.contains("reddedilen_zaten_kayıtlı=1"), line);
        assertTrue(line.contains("kaydedilen=2"));
        assertTrue(line.contains("mükerrer=1"));
        assertTrue(line.contains("alarm=1"));
        assertTrue(line.contains("reddedilen=1"));
    }
}
