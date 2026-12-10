package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.testsupport.TestKafka;

/**
 * Projenin ana iddiası, gerçek Kafka ve gerçek PostgreSQL üzerinden işleme servisinin kendi döngüsüyle: aynı
 * {@code eventId} iki kez gelince tek satır oluşur ve ek alarm üretilmez (Y2).
 */
@Tag("entegrasyon")
class MukerrerAkisTest {

    private final String run = UUID.randomUUID().toString().substring(0, 8);
    private final String topic = "y2-" + run;
    private final String group = "y2-grup-" + run;

    @Test
    void ayni_event_id_iki_kez_gelince_tek_satir_ve_ek_alarm_yok() {
        TestKafka.get().createTopic(topic, 1);
        // 90 °C eşik dışıdır (V2: 10-50): ilk gelişte alarm beklenir, ikincisinde yeni alarm olmamalı
        SensorReading hot = TestData.temperature(UUID.randomUUID(), "y2-" + run, 90);
        RunningService.send(topic, List.of(hot, hot));

        try (RunningService service = new RunningService(topic, group)) {
            service.await(() -> service.stats.receivedCount() == 2, "iki mesaj işlendi");
            service.await(() -> RunningService.committed(group, topic, 0) == 2, "offset kaydedildi");

            assertEquals(1, service.stats.savedCount(), "kaydedilen");
            assertEquals(1, service.stats.duplicateCount(), "mükerrer");
            assertEquals(1, service.stats.alarmCount(), "alarm sayacı");
        }

        assertEquals(1, RunningService.count("SELECT count(*) FROM readings WHERE event_id = ?", hot.eventId()), "satır");
        assertEquals(1, RunningService.count("SELECT count(*) FROM alarms a JOIN readings r ON r.id = a.reading_id "
                + "WHERE r.event_id = ?", hot.eventId()), "alarm satırı");
        assertEquals(1, RunningService.count("SELECT count(*) FROM duplicate_events WHERE event_id = ? "
                + "AND cause = 'TEKRAR_GONDERIM'", hot.eventId()), "mükerrer kaydı");
        System.out.println("Y2 | ayni eventId x2: satir=1, alarm=1 (ek alarm 0), mukerrer=1, offset=2");
    }
}
