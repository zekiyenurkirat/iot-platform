package tr.edu.sakarya.iot.processing;

import tr.edu.sakarya.iot.testsupport.TestPostgres;

/** İşleme servisinin test veritabanına bağlantısı: servisle aynı, en az yetkili rol. */
final class TestDatabase {

    private TestDatabase() {
    }

    static ProcessingConfig.DbSettings processingSettings() {
        TestPostgres db = TestPostgres.get();
        return new ProcessingConfig.DbSettings("127.0.0.1", db.port(), TestPostgres.DATABASE, "iot_processing",
                db.processingPassword());
    }
}
