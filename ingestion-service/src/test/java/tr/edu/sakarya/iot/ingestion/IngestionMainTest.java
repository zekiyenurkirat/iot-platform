package tr.edu.sakarya.iot.ingestion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IngestionMainTest {

    @Test
    void ozet_uc_istenen_sayaci_ve_bekleyeni_gosterir() {
        IngestionStats s = new IngestionStats();
        s.received();
        s.received();
        s.kafkaWritten();
        s.rejected();

        String text = IngestionMain.summary(s, 0, true);

        assertTrue(text.contains("alınan                              : 2"), text);
        assertTrue(text.contains("Kafka'ya yazılan                    : 1"), text);
        assertTrue(text.contains("reddedilen                          : 1"), text);
        assertTrue(text.contains("bekleyen (onaylanmamış)             : 0"), text);
        assertTrue(text.contains("SONUÇ: TEMİZ KAPANIŞ"), text);
    }

    @Test
    void bekleyen_varsa_ozet_bunu_acikca_soyler() {
        String text = IngestionMain.summary(new IngestionStats(), 3, false);

        assertTrue(text.contains("KAPANIŞ SÜRESİ DOLDU"), text);
        assertTrue(text.contains("yeniden iletilecek"), text);
        assertFalse(text.contains("TEMİZ KAPANIŞ"), text);
    }

    @Test
    void yardim_metni_ortam_degiskenlerini_ve_parolanin_komut_satirindan_alinmadigini_soyler() {
        String usage = IngestionMain.usage();

        for (String name : new String[] {"MQTT_HOST", "MQTT_PASSWORD", "MQTT_CLIENT_ID", "KAFKA_BOOTSTRAP_SERVERS",
                "KAFKA_TOPIC", "KAFKA_DELIVERY_TIMEOUT_MS", "INGESTION_MAX_PAYLOAD_BYTES"}) {
            assertTrue(usage.contains(name), name + " yardım metninde yok");
        }
        assertTrue(usage.contains("komut satırından alınmaz"));
    }
}
