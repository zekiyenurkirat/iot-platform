package tr.edu.sakarya.iot.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/** Y1: şema, boş bir veritabanında compose'daki sırayla (roller, sonra göçler) kurulur. */
@Tag("entegrasyon")
class SchemaMigrationTest {

    private static long number(Statement s, String sql) throws SQLException {
        try (ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    void bos_veritabaninda_roller_iki_kez_calisir_ve_gocler_bir_kez_uygulanir() throws Exception {
        TestPostgres db = TestPostgres.get();
        String name = "y1_" + UUID.randomUUID().toString().substring(0, 8);
        db.createEmptyDatabase(name);

        db.createRoles(name);
        db.createRoles(name);   // roller.sql tekrar çalıştırılabilir (compose her "up"ta çalıştırır)
        assertEquals(ProcessingMain.REQUIRED_SCHEMA_VERSION, db.migrate(name), "bütün göçler uygulandı");
        assertEquals(0, db.migrate(name), "ikinci çalıştırmada yapılacak göç yok");

        try (Connection c = db.connect(name, TestPostgres.ADMIN_USER, db.adminPassword()); Statement s = c.createStatement()) {
            assertEquals(ProcessingMain.REQUIRED_SCHEMA_VERSION, number(s,
                    "SELECT count(*) FROM flyway_schema_history WHERE success AND installed_by = 'iot_flyway'"));
            assertEquals(0, number(s, "SELECT count(*) FROM pg_tables WHERE schemaname = 'public' "
                    + "AND tableowner <> 'iot_flyway'"), "tabloların sahibi yalnızca iot_flyway");
            assertEquals(1, number(s, "SELECT count(*) FROM pg_constraint WHERE conname = 'uq_readings_event_id' "
                    + "AND contype = 'u'"));
            assertEquals(3, number(s, "SELECT count(*) FROM thresholds"));
            assertEquals(2, number(s, "SELECT count(*) FROM users WHERE password_hash LIKE '$2a$10$%'"));
        }
        System.out.println("Y1 | bos veritabani: roller x2, " + ProcessingMain.REQUIRED_SCHEMA_VERSION
                + " goc, tekrar calistirmada 0, UNIQUE(event_id) var");
    }

    @Test
    void ayni_event_id_ikinci_kez_eklenemez() throws Exception {
        try (Connection c = TestPostgres.get().admin(); Statement s = c.createStatement()) {
            c.setAutoCommit(false);   // sonunda geri alınır
            String device = "y1-" + UUID.randomUUID().toString().substring(0, 8);
            String insert = "INSERT INTO readings (event_id, device_id, value, measured_at) VALUES ('" + UUID.randomUUID()
                    + "', '" + device + "', 1, now())";
            s.execute("INSERT INTO devices (device_id, sensor_type, unit) VALUES ('" + device + "', 'TEMPERATURE', 'C')");
            s.execute(insert);

            SQLException duplicate = assertThrows(SQLException.class, () -> s.execute(insert));

            assertEquals("23505", duplicate.getSQLState(), duplicate.getMessage());
            c.rollback();
        }
    }
}
