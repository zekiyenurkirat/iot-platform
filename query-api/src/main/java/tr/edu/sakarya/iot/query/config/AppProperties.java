package tr.edu.sakarya.iot.query.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code app.*} ayarları. {@link Jwt#toString()} anahtarı gizler. */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Login login) {

    /** Girişte deneme sınırı: art arda bu kadar yanlışta bu kadar saniye engel. */
    public record Login(int maxFailures, long lockSeconds) {
    }

    public record Jwt(String secret, long ttlMinutes) {
        @Override
        public String toString() {
            return "Jwt[secret=****, ttlMinutes=" + ttlMinutes + "]";
        }
    }

    public record Cors(List<String> allowedOrigins) {
    }
}
