package tr.edu.sakarya.iot.query.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Eksik zorunlu ayarla API <b>başlamaz</b> ve hangisinin eksik olduğunu söyler. Veritabanı portunun varsayılanı yoktur:
 * yanlış bir veritabanına bağlanmamak için açıkça verilir (problem notları P10).
 */
@Configuration
public class RequiredSettings {

    public RequiredSettings(Environment environment) {
        require(environment, "spring.datasource.url",
                "DB_PORT tanımlı değil (scripts/run-query-api.ps1 .env'deki POSTGRES_HOST_PORT'u verir)");
        if (environment.getProperty("server.ssl.enabled", Boolean.class, false)) {
            require(environment, "server.ssl.key-store",
                    "API_KEYSTORE tanımlı değil: API yalnızca HTTPS çalışır (scripts/generate-certs.ps1)");
            require(environment, "server.ssl.key-store-password", "API_KEYSTORE_PASSWORD tanımlı değil");
        }
    }

    /** Değer boşsa ya da içindeki bir yer tutucu çözülemiyorsa başlatmayı durdurur. */
    static void require(Environment environment, String property, String message) {
        String value;
        try {
            value = environment.getProperty(property);
        } catch (IllegalArgumentException unresolved) {
            throw new IllegalStateException(message, unresolved);
        }
        if (value == null || value.isBlank() || value.contains("${")) {
            throw new IllegalStateException(message);
        }
    }
}
