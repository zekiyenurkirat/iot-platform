package tr.edu.sakarya.iot.testsupport;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.testcontainers.containers.ExecConfig;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Tek kullanımlık PostgreSQL 16; compose'daki sırayla kurulur: servis rolleri ({@code db/roller.sql}), sonra Flyway
 * göçleri ({@code db/migration}). Test JVM'i başına bir kez başlar ve bütün test sınıflarınca paylaşılır; JVM kapanınca
 * Testcontainers siler. Veri bellektedir (tmpfs), disk açılmaz.
 */
public final class TestPostgres {

    public static final String DATABASE = "iot_test";
    public static final String ADMIN_USER = "iot";
    private static final String DATA_DIR = "/var/lib/postgresql/data";

    private static TestPostgres instance;

    private final String adminPassword = Containers.randomPassword();
    private final String flywayPassword = Containers.randomPassword();
    private final String processingPassword = Containers.randomPassword();
    private final String apiPassword = Containers.randomPassword();
    /** V3 göçünün oluşturduğu {@code admin} ve {@code viewer} kullanıcılarının bu çalıştırmaya özel parolaları. */
    private final String adminLoginPassword = Containers.randomPassword();
    private final String viewerLoginPassword = Containers.randomPassword();
    private final PostgreSQLContainer container;

    private TestPostgres() {
        Containers.requireRyukDisabled();
        container = new PostgreSQLContainer("postgres:16-alpine")
                .withDatabaseName(DATABASE)
                .withUsername(ADMIN_USER)
                .withPassword(adminPassword)
                .withTmpFs(Map.of(DATA_DIR, "rw"))
                .withCreateContainerCmdModifier(cmd -> Containers.publishOnLoopback(cmd, 5432));
        container.start();
        createRoles(DATABASE);
        migrate(DATABASE);
    }

    public static synchronized TestPostgres get() {
        if (instance == null) {
            instance = new TestPostgres();
        }
        return instance;
    }

    /** {@code db/roller.sql}'i süper kullanıcıyla çalıştırır (compose'daki db-roles işi). Tekrar çalıştırılabilir. */
    public void createRoles(String database) {
        container.copyFileToContainer(
                MountableFile.forHostPath(Containers.projectRoot().resolve("db/roller.sql")), "/tmp/roller.sql");
        ExecConfig psql = ExecConfig.builder()
                .command(new String[] {"psql", "-q", "-U", ADMIN_USER, "-d", database, "-f", "/tmp/roller.sql"})
                .envVars(Map.of("DB_FLYWAY_PASSWORD", flywayPassword, "DB_PROCESSING_PASSWORD", processingPassword,
                        "DB_API_PASSWORD", apiPassword))
                .build();
        try {
            var result = container.execInContainer(psql);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("roller.sql başarısız: " + result.getStderr());
            }
        } catch (IOException e) {
            throw new IllegalStateException("roller.sql çalıştırılamadı", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("roller.sql kesildi", e);
        }
    }

    /** Göçleri {@code iot_flyway} rolüyle uygular; uygulanan göç sayısını döndürür. */
    public int migrate(String database) {
        return Flyway.configure()
                .dataSource(jdbcUrl(database), "iot_flyway", flywayPassword)
                .locations("filesystem:" + Containers.projectRoot().resolve("db/migration"))
                .placeholders(Map.of("admin_password", adminLoginPassword, "viewer_password", viewerLoginPassword))
                .load()
                .migrate()
                .migrationsExecuted;
    }

    /** Aynı sunucuda boş bir veritabanı daha (şema testi için). */
    public void createEmptyDatabase(String name) throws SQLException {
        try (Connection c = connect(DATABASE, ADMIN_USER, adminPassword); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + name);
        }
    }

    public Connection connect(String database, String user, String password) throws SQLException {
        return DriverManager.getConnection(jdbcUrl(database), user, password);
    }

    /** Deneme verisi hazırlamak için süper kullanıcı bağlantısı; sınanan kod bunu kullanmaz. */
    public Connection admin() throws SQLException {
        return connect(DATABASE, ADMIN_USER, adminPassword);
    }

    public int port() {
        return container.getMappedPort(5432);
    }

    public String jdbcUrl(String database) {
        return "jdbc:postgresql://127.0.0.1:" + port() + "/" + database;
    }

    public String adminPassword() {
        return adminPassword;
    }

    public String processingPassword() {
        return processingPassword;
    }

    public String apiPassword() {
        return apiPassword;
    }

    public String adminLoginPassword() {
        return adminLoginPassword;
    }

    public String viewerLoginPassword() {
        return viewerLoginPassword;
    }
}
