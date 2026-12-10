package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.common.model.SensorReading;
import tr.edu.sakarya.iot.testsupport.TestKafka;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * Y6: PostgreSQL gerçek bir kilitlenmede (40P01) servisin işlemini iptal edince döngü offset'i ilerletmeden aynı grubu
 * yeniden dener.
 *
 * <p>Kurulum: başka bir işlem ikinci mesajın {@code eventId}'sini yazıp bekletir; servis birinciyi yazar, ikincide
 * kilide takılır; öteki işlem birincinin {@code eventId}'sini de yazmak isteyince çevrim oluşur. PostgreSQL kilitlenme
 * denetimini yalnızca bekleyen tarafta, bekleme süresi dolunca bir kez yapar; kurban servis olsun diye servis rolünün
 * süresi kısa (3 sn), öteki oturumunki uzun tutulur.
 */
@Tag("entegrasyon")
class KilitlenmeTest {

    private static void insert(Connection c, SensorReading r) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO readings (event_id, device_id, value, measured_at) VALUES (?, ?, 25, now())")) {
            ps.setObject(1, r.eventId());
            ps.setString(2, r.deviceId());
            ps.executeUpdate();
        }
    }

    private static void admin(String sql) throws SQLException {
        try (Connection c = TestPostgres.get().admin(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    @Test
    void gercek_kilitlenmede_dongu_ayni_grubu_yeniden_dener() throws Exception {
        String run = UUID.randomUUID().toString().substring(0, 8);
        String topic = "y6-" + run;
        String group = "y6-grup-" + run;
        String device = "y6-" + run;
        SensorReading first = TestData.temperature(UUID.randomUUID(), device, 25);
        SensorReading second = TestData.temperature(UUID.randomUUID(), device, 25);
        TestKafka.get().createTopic(topic, 1);
        RunningService.send(topic, List.of(first, second));
        admin("INSERT INTO devices (device_id, sensor_type, unit) VALUES ('" + device + "', 'TEMPERATURE', 'C')");
        admin("ALTER ROLE iot_processing SET deadlock_timeout = '3s'");

        try (Connection other = TestPostgres.get().admin()) {
            other.setAutoCommit(false);
            try (Statement s = other.createStatement()) {
                s.execute("SET deadlock_timeout = '60s'");
            }
            insert(other, second);

            try (RunningService service = new RunningService(topic, group)) {
                service.await(() -> RunningService.count("SELECT count(*) FROM pg_stat_activity "
                        + "WHERE usename = 'iot_processing' AND wait_event_type = 'Lock'") == 1, "servis kilitte bekliyor");
                insert(other, first);   // çevrim kuruldu; PostgreSQL servisin işlemini iptal edince bu satır yazılır
                other.rollback();       // öteki işlem vazgeçer: yeniden denemede iki mesaj da yazılabilir

                service.await(() -> service.stats.savedCount() == 2, "yeniden denemede iki mesaj da yazıldı");
                service.await(() -> RunningService.committed(group, topic, 0) == 2, "offset kaydedildi");
                assertTrue(service.stats.errorCount() >= 1, "kilitlenme veritabanı hatası olarak sayıldı");
                assertEquals(2, service.stats.receivedCount(), "grup bir kez işlenmiş sayılır");
                System.out.println("Y6 | gercek kilitlenme: veritabani hatasi=" + service.stats.errorCount()
                        + ", yeniden denemede kaydedilen=2, offset=2");
            }
        } finally {
            admin("ALTER ROLE iot_processing RESET deadlock_timeout");
        }
        assertEquals(2, RunningService.count("SELECT count(*) FROM readings WHERE device_id = ?", device));
    }
}
