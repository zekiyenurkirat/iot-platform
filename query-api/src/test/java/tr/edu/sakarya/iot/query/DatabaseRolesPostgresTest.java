package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/**
 * V6 yetkileri gerçek veritabanında: servis rollerinin işi dışındaki her şey "permission denied" (42501) olmalı.
 * Roller ve yetkiler {@code db/roller.sql} ile V6 göçünden gelir (Testcontainers).
 */
@Tag("entegrasyon")
class DatabaseRolesPostgresTest {

    private static Connection api() throws SQLException {
        TestPostgres db = TestPostgres.get();
        return db.connect(TestPostgres.DATABASE, "iot_api", db.apiPassword());
    }

    private static Connection processing() throws SQLException {
        TestPostgres db = TestPostgres.get();
        return db.connect(TestPostgres.DATABASE, "iot_processing", db.processingPassword());
    }

    /** İşlem içinde dener ve geri alır: izin verilse bile veri değişmez. */
    private static void assertDenied(Connection c, String sql) throws SQLException {
        c.setAutoCommit(false);
        try (Statement statement = c.createStatement()) {
            SQLException denied = assertThrows(SQLException.class, () -> statement.execute(sql), sql);
            assertEquals("42501", denied.getSQLState(), sql + " -> " + denied.getMessage());
        } finally {
            c.rollback();
        }
    }

    @Test
    void api_rolu_yalnizca_okur_ve_esik_gunceller() throws Exception {
        try (Connection c = api()) {
            assertDenied(c, "INSERT INTO readings (event_id, device_id, value, measured_at) "
                    + "VALUES (gen_random_uuid(), 'x', 1, now())");
            assertDenied(c, "DELETE FROM readings");
            assertDenied(c, "TRUNCATE alarms");
            assertDenied(c, "UPDATE users SET role = 'ADMIN'");
            assertDenied(c, "INSERT INTO users (username, password_hash, role) VALUES ('x', 'x', 'ADMIN')");
            assertDenied(c, "UPDATE thresholds SET sensor_type = 'X'");
            assertDenied(c, "CREATE TABLE deneme (a int)");
        }
    }

    @Test
    void isleme_rolu_kullanicilari_goremez_ve_silemez() throws Exception {
        try (Connection c = processing()) {
            assertDenied(c, "SELECT username FROM users");
            assertDenied(c, "UPDATE thresholds SET max_value = 100");
            assertDenied(c, "DELETE FROM readings");
            assertDenied(c, "UPDATE readings SET value = 0");
            assertDenied(c, "DROP TABLE alarms");
        }
    }
}
