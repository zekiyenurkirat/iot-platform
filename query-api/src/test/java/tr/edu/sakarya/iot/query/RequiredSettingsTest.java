package tr.edu.sakarya.iot.query;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** Eksik ayarla uygulama başlamaz (gerçek başlatma denemesi; veritabanı gerekmez). */
class RequiredSettingsTest {

    private static String startFailure(String... properties) {
        // Komut satırı parametresi: application.properties'ten önceliklidir
        List<String> all = new ArrayList<>(List.of("--spring.datasource.password=yalnizca-test",
                "--app.jwt.secret=yalnizca-test-anahtari-0123456789abcdef"));
        all.addAll(List.of(properties));
        Exception failure = assertThrows(Exception.class, () -> new SpringApplicationBuilder(QueryApiApplication.class)
                .web(WebApplicationType.NONE)
                .run(all.toArray(String[]::new))
                .close());
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            messages.append(cause.getMessage()).append('\n');
        }
        return messages.toString();
    }

    @Test
    void db_port_verilmezse_uygulama_baslamaz_ve_nedenini_soyler() {
        String messages = startFailure("--server.ssl.enabled=false");

        assertTrue(messages.contains("DB_PORT tanımlı değil"), messages);
    }

    @Test
    void anahtar_deposu_verilmezse_uygulama_baslamaz() {
        String messages = startFailure("--DB_PORT=1");

        assertTrue(messages.contains("API_KEYSTORE tanımlı değil"), messages);
    }
}
