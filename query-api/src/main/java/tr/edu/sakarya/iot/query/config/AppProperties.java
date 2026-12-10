package tr.edu.sakarya.iot.query.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code app.*} ayarları. {@link Jwt#toString()} anahtarı gizler. */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors) {

    public record Jwt(String secret, long ttlMinutes) {
        @Override
        public String toString() {
            return "Jwt[secret=****, ttlMinutes=" + ttlMinutes + "]";
        }
    }

    public record Cors(List<String> allowedOrigins) {
    }
}
