package tr.edu.sakarya.iot.query.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Yanlış yapılandırma başlangıçta durdurulur. */
class ConfigGuardTest {

    private static AppProperties properties(String secret, String origin) {
        return new AppProperties(new AppProperties.Jwt(secret, 60), new AppProperties.Cors(List.of(origin)),
                new AppProperties.Login(5, 60));
    }

    @Test
    void kisa_jwt_anahtari_reddedilir() {
        assertThrows(IllegalStateException.class, () -> new JwtConfig().jwtKey(properties("kisa", "http://localhost:5173")));
    }

    @Test
    void her_kaynaga_izin_veren_cors_reddedilir() {
        assertThrows(IllegalStateException.class,
                () -> new SecurityConfig().corsConfigurationSource(properties("x".repeat(40), "*")));
    }

    @Test
    void anahtar_metne_donusturmede_gorunmez() {
        assertFalse(properties("cok-gizli-anahtar-0123456789abcdef", "x").jwt().toString().contains("cok-gizli"));
    }
}
