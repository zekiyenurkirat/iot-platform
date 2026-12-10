package tr.edu.sakarya.iot.query;

import org.springframework.test.context.DynamicPropertyRegistry;
import tr.edu.sakarya.iot.testsupport.TestPostgres;

/** Spring bağlamını test veritabanına, API'nin kendi (en az yetkili) rolüyle bağlar. */
final class TestDatabase {

    private TestDatabase() {
    }

    static void register(DynamicPropertyRegistry registry) {
        TestPostgres db = TestPostgres.get();
        registry.add("DB_PORT", db::port);
        registry.add("spring.datasource.url", () -> db.jdbcUrl(TestPostgres.DATABASE));
        registry.add("spring.datasource.username", () -> "iot_api");
        registry.add("spring.datasource.password", db::apiPassword);
    }
}
