package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * V6 yetkileri gerçek veritabanında: servis rollerinin işi dışındaki her şey "permission denied" (42501) olmalı.
 * Yalnızca {@code U9_TEST_DB_NAME} verildiğinde çalışır (aksi halde Skipped); veri yazmaz, silmez.
 */
class DatabaseRolesPostgresTest {

    private static final String ENV = "U9_TEST_DB_NAME";
    private static final String SKIP = "Veritabanı yetki testi çalıştırılmadı: U9_TEST_DB_NAME verilmedi";

    private static Connection as(String user, String passwordVariable) throws SQLException {
        String name = System.getenv(ENV);
        if (!name.endsWith("_test")) {
            throw new IllegalStateException(ENV + " '_test' ile bitmeli: " + name);
        }
        String port = Objects.requireNonNull(System.getenv("U9_TEST_DB_PORT"), "U9_TEST_DB_PORT verilmedi");
        return DriverManager.getConnection("jdbc:postgresql://localhost:" + port + "/" + name, user,
                System.getenv(passwordVariable));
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
    @EnabledIfEnvironmentVariable(named = ENV, matches = ".+", disabledReason = SKIP)
    void api_rolu_yalnizca_okur_ve_esik_gunceller() throws Exception {
        try (Connection c = as("iot_api", "U9_TEST_API_PASSWORD")) {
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
    @EnabledIfEnvironmentVariable(named = ENV, matches = ".+", disabledReason = SKIP)
    void isleme_rolu_kullanicilari_goremez_ve_silemez() throws Exception {
        try (Connection c = as("iot_processing", "U9_TEST_PROCESSING_PASSWORD")) {
            assertDenied(c, "SELECT username FROM users");
            assertDenied(c, "UPDATE thresholds SET max_value = 100");
            assertDenied(c, "DELETE FROM readings");
            assertDenied(c, "UPDATE readings SET value = 0");
            assertDenied(c, "DROP TABLE alarms");
        }
    }
}
